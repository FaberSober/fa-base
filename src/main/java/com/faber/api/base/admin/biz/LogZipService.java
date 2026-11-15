package com.faber.api.base.admin.biz;

import com.faber.core.exception.BuzzException;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.stream.Stream;

@Service
public class LogZipService {
    public List<Path> findFiles(Path root, String type, String startDate, String endDate) throws IOException {
        if (!"total".equals(type) && !"error".equals(type)) throw new BuzzException("日志类型无效");
        LocalDate start;
        LocalDate end;
        try {
            start = LocalDate.parse(startDate);
            end = LocalDate.parse(endDate);
        } catch (DateTimeParseException | NullPointerException e) {
            throw new BuzzException("日期格式无效");
        }
        if (start.isAfter(end)) throw new BuzzException("开始日期不能晚于结束日期");
        Path directory = root.resolve(type);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) throw new BuzzException("所选日期没有日志文件");
        try (Stream<Path> paths = Files.walk(directory, 4)) {
            List<Path> files = paths.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .filter(p -> p.getFileName().toString().endsWith(".log"))
                    .filter(p -> inRange(directory.relativize(p), start, end))
                    .sorted().toList();
            if (files.isEmpty()) throw new BuzzException("所选日期没有日志文件");
            return files;
        }
    }

    private boolean inRange(Path relative, LocalDate start, LocalDate end) {
        if (relative.getNameCount() != 4) return false;
        try {
            LocalDate date = LocalDate.of(Integer.parseInt(relative.getName(0).toString()),
                    Integer.parseInt(relative.getName(1).toString()), Integer.parseInt(relative.getName(2).toString()));
            return !date.isBefore(start) && !date.isAfter(end);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public void writeZip(Path root, List<Path> files, OutputStream output) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            for (Path file : files) {
                zip.putNextEntry(new ZipEntry(root.relativize(file).toString().replace('\\', '/')));
                Files.copy(file, zip);
                zip.closeEntry();
                zip.flush();
            }
        }
    }
}
