package com.faber.api.base.admin.service;

import cn.hutool.crypto.digest.DigestUtil;
import com.faber.core.exception.BuzzException;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.*;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;

/** 仅在内存索引普通单卷 ZIP，不向磁盘写入成员路径。 */
public final class PreviewArchive {
    private PreviewArchive() {}

    public record Entry(String path, long size, String reason) {}
    public record Index(String revision, List<Entry> entries) {}
    public record Member(String extension, byte[] bytes) {}

    private static final int MIB = 1024 * 1024;
    private static final Set<String> TEXT = Set.of("txt", "log", "md", "json", "java", "sql", "xml", "js", "ts", "py", "go");
    private static final Set<String> MEDIA = Set.of("jpg", "jpeg", "png", "webp", "gif", "mp3", "wav", "mp4", "webm");
    private static final Set<String> SHEETS = Set.of("xls", "xlsx", "csv", "tsv");

    public static boolean sheet(String extension) {
        return SHEETS.contains(extension);
    }

    public static Index index(byte[] data) {
        return new Index(DigestUtil.sha256Hex(data), inspect(data, false, -1).entries());
    }

    public static Member member(byte[] data, String revision, int index) {
        if (index < 0 || !DigestUtil.sha256Hex(data).equals(revision)) throw invalid();
        Member result = inspect(data, false, index).member();
        if (result == null) throw invalid();
        return result;
    }

    public static void checkSheet(String extension, byte[] data) {
        if (!sheet(extension) || data.length == 0 || data.length > PreviewPdfService.LIMIT) throw invalid();
        if ("xlsx".equals(extension)) {
            inspect(data, true, -1);
        } else if ("xls".equals(extension)) {
            try (var ole = new POIFSFileSystem(new ByteArrayInputStream(data))) {
                var root = ole.getRoot();
                for (String stream : List.of("Workbook", "Book")) {
                    if (root.hasEntry(stream) && root.getEntry(stream).isDocumentEntry()) return;
                }
            } catch (IOException | RuntimeException ex) {
                throw invalid();
            }
            throw invalid();
        } else {
            for (byte b : data) if (b == 0) throw invalid();
        }
    }

    // 在 ZIP 库按目录分配对象之前限制目录大小和条目数。排除 ZIP64、分卷包和自解压包。
    private static int count(byte[] data, boolean workbook) {
        ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (data.length < 22 || data.length > PreviewPdfService.LIMIT || b.getInt(0) != 0x04034b50) throw invalid();
        for (int pos = data.length - 22; pos >= Math.max(0, data.length - 65557); pos--) {
            if (b.getInt(pos) != 0x06054b50 || pos + 22 + Short.toUnsignedInt(b.getShort(pos + 20)) != data.length) continue;
            int entries = Short.toUnsignedInt(b.getShort(pos + 10));
            int size = b.getInt(pos + 12);
            if (entries < 1 || entries > (workbook ? 4096 : 500) || b.getInt(pos + 4) != 0
                    || entries != b.getShort(pos + 8) || size < 46 || size > (workbook ? MIB : MIB / 2)
                    || b.getInt(pos + 16) != pos - size || pos < size) throw invalid();
            return entries;
        }
        throw invalid();
    }

    private record Scan(List<Entry> entries, Member member) {}

    private static Scan inspect(byte[] data, boolean workbook, int selected) {
        int count = count(data, workbook);
        List<Entry> entries = new ArrayList<>();
        Set<String> paths = new HashSet<>();
        long remaining = (workbook ? 48L : 256L) * MIB;
        Member member = null;
        try (ZipFile zip = ZipFile.builder().setByteArray(data).get()) {
            var files = zip.getEntries();
            while (files.hasMoreElements()) {
                ZipArchiveEntry file = files.nextElement();
                String path = file.getName();
                long size = file.getSize();
                if (--count < 0 || size < 0 || size > remaining || file.isUnixSymlink()
                        || file.getGeneralPurposeBit().usesEncryption() || !zip.canReadEntryData(file)
                        || (file.getMethod() != ZipEntry.STORED && file.getMethod() != ZipEntry.DEFLATED)
                        || !Arrays.equals(file.getRawName(), path.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        || !safePath(path) || !paths.add(path)) throw invalid();
                remaining -= size;
                if (file.isDirectory()) {
                    if (size != 0) throw invalid();
                    continue;
                }
                if (workbook) {
                    verify(zip, file, false);
                    continue;
                }
                String ext = path.substring(path.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
                boolean supported = path.lastIndexOf('.') > path.lastIndexOf('/') && (TEXT.contains(ext)
                        || MEDIA.contains(ext) || sheet(ext) || PreviewPdfService.supports(ext));
                String reason = !supported ? "不支持预览" : size == 0 ? "空文件"
                        : size > (TEXT.contains(ext) ? MIB : PreviewPdfService.LIMIT) ? "文件过大" : null;
                if (entries.size() == selected) {
                    if (reason != null) throw invalid();
                    member = new Member(ext, verify(zip, file, true));
                }
                entries.add(new Entry(path, size, reason));
            }
            if (count != 0 || (workbook && !(paths.contains("[Content_Types].xml") && paths.contains("xl/workbook.xml")))
                    || (!workbook && (entries.isEmpty() || paths.contains("[Content_Types].xml")))) throw invalid();
            return new Scan(entries, member);
        } catch (IOException | RuntimeException ex) {
            throw invalid();
        }
    }

    private static boolean safePath(String path) {
        if (path.length() > 512 || path.contains("\\") || path.contains(":") || path.chars().anyMatch(Character::isISOControl)) return false;
        String[] parts = path.replaceFirst("/$", "").split("/", -1);
        return parts.length <= 12 && Arrays.stream(parts).noneMatch(s -> s.isBlank() || s.equals(".") || s.equals(".."));
    }

    // 按实际输出量和 CRC 核验，工作簿流式检查，普通 ZIP 只解压被选中的成员。
    private static byte[] verify(ZipFile zip, ZipArchiveEntry file, boolean retain) throws IOException {
        CRC32 crc = new CRC32();
        byte[] result = retain ? new byte[(int) file.getSize()] : null;
        byte[] buffer = new byte[8192];
        int total = 0;
        try (var in = zip.getInputStream(file)) {
            for (int n; (n = in.read(buffer)) != -1;) {
                if (n > file.getSize() - total) throw invalid();
                crc.update(buffer, 0, n);
                if (retain) System.arraycopy(buffer, 0, result, total, n);
                total += n;
            }
        }
        if (total != file.getSize() || crc.getValue() != file.getCrc()) throw invalid();
        return result;
    }

    private static BuzzException invalid() {
        return new BuzzException("压缩包或工作簿无效、已变更或超出预览限制");
    }
}
