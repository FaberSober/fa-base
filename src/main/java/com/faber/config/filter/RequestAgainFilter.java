package com.faber.config.filter;

import cn.hutool.core.util.StrUtil;
import cn.hutool.http.useragent.UserAgent;
import cn.hutool.http.useragent.UserAgentUtil;
import com.faber.api.base.admin.biz.ConfigSysBiz;
import com.faber.api.base.admin.biz.LogApiBiz;
import com.faber.api.base.admin.entity.LogApi;
import com.faber.core.config.filter.wrapper.BodyHttpServletRequestWrapper;
import com.faber.core.config.filter.wrapper.BodyHttpServletResponseWrapper;
import com.faber.core.constant.CommonConstants;
import com.faber.core.context.BaseContextHandler;
import com.faber.core.enums.LogCrudEnum;
import com.faber.core.utils.IpUtils;
import com.faber.core.vo.utils.IpAddr;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.util.ContentCachingRequestWrapper;
import java.nio.charset.StandardCharsets;
import org.springframework.util.AntPathMatcher;

import jakarta.servlet.*;
import jakarta.servlet.annotation.WebFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;

@Slf4j
@WebFilter(filterName = "RequestAgainFilter", urlPatterns = "/api/*", asyncSupported = true)
public class RequestAgainFilter implements Filter {

    private static final Set<String> NO_LOG_APIS = Set.of("/api/base/admin/logApi/page",
            "/api/base/admin/logLogin/page", "/api/base/admin/configSys/getSystemConfig");
    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final Set<String> SKIP_URLS = new HashSet<>();

    static boolean skipWrapping(HttpServletRequest request, String path) {
        return matchesSkipUrl(path) || "websocket".equalsIgnoreCase(request.getHeader("upgrade"))
                || path.contains("/api/websocket/base");
    }

    public static void addSkipUrl(String url) {
        SKIP_URLS.add(url);
    }

    private static final String TRUNCATED = "[正文超限，已截断]";

    @Value("${fa.log.body-limit-bytes:16384}")
    int bodyLimit = 16384;

    @Resource LogApiBiz logApiBiz;
    @Resource ConfigSysBiz configSysBiz;

    @Override
    public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse, FilterChain filterChain) throws IOException, ServletException {
        long startTime = System.currentTimeMillis();
        HttpServletRequest request = (HttpServletRequest) servletRequest;
        HttpServletResponse response = (HttpServletResponse) servletResponse;

        // 判断是否是跳过判断的URL
        String uri = getRequestPath(request);
        boolean jobLogReadRequest = isJobLogReadRequest(request.getMethod(), uri);
        if (jobLogReadRequest) {
            response.setHeader("Cache-Control", "private, no-store");
        }
        boolean filePreviewRequest = isFilePreviewCredentialRequest(uri);
        if (filePreviewRequest) {
            response.setHeader("Cache-Control", "private, no-store");
            response.setHeader("Referrer-Policy", "no-referrer");
        }
        if (skipWrapping(request, uri) || NO_LOG_APIS.contains(uri) || jobLogReadRequest || filePreviewRequest) {
            filterChain.doFilter(servletRequest, servletResponse);
            return;
        }

        String logSaveLevel = configSysBiz.getConfig().getLogSaveLevel();
        if ("no".equalsIgnoreCase(logSaveLevel)) { // no log save
            filterChain.doFilter(servletRequest, servletResponse);
            return;
        }

        // HEAD类型不记录
        if ("HEAD".equalsIgnoreCase(request.getMethod())) {
            filterChain.doFilter(servletRequest, servletResponse);
            return;
        }

        boolean captureDetail = bodyLimit > 0 && "all".equalsIgnoreCase(logSaveLevel);
        HttpServletRequest input = request;
        if (captureDetail && !(request instanceof BodyHttpServletRequestWrapper) && isJson(request.getContentType())) {
            input = new ContentCachingRequestWrapper(request, bodyLimit) {
                @Override
                public String getCharacterEncoding() {
                    // Spring 缓存包装器缺省使用 ISO-8859-1，JSON 未声明编码时应按 UTF-8 读取。
                    String encoding = request.getCharacterEncoding();
                    return encoding == null ? StandardCharsets.UTF_8.name() : encoding;
                }

                @Override
                public ServletInputStream getInputStream() throws IOException {
                    if (Boolean.TRUE.equals(request.getAttribute("FaNoLog")) || !ApiLogPrivacy.allowBody(request)) {
                        return request.getInputStream();
                    }
                    return super.getInputStream();
                }

                @Override
                protected void handleContentOverflow(int limit) {
                    request.setAttribute("FaRequestTruncated", true);
                }
            };
        }
        BodyHttpServletResponseWrapper output = new BodyHttpServletResponseWrapper(response, bodyLimit,
                () -> captureDetail && allowResponse(request, response));
        filterChain.doFilter(input, output);
        // 异步输出交给容器继续写入，不能在初次调度结束时读取未完成的正文。
        if (request.isAsyncStarted()) return;
        output.finishWriter();
        if (Boolean.TRUE.equals(request.getAttribute("FaNoLog"))) return;

        boolean detail = captureDetail && ApiLogPrivacy.allowBody(request);
        LogApi logApi = new LogApi();

        logApi.setBiz(StrUtil.toString(request.getAttribute("FaLogBiz")));
        logApi.setOpr(StrUtil.toString(request.getAttribute("FaLogOpr")));
        logApi.setOprRemark(BaseContextHandler.getLogOprRemark());
        logApi.setCrud((LogCrudEnum) request.getAttribute("FaLogCrud"));

        logApi.setUrl(ApiLogPrivacy.route(request));
        logApi.setMethod(request.getMethod());
        logApi.setAgent(request.getHeader("User-Agent"));

        // 解析agent字符串
        UserAgent ua = UserAgentUtil.parse(logApi.getAgent());
        if (ua != null) {
            logApi.setOs(ua.getOs().toString());
            logApi.setBrowser(ua.getBrowser().toString());
            logApi.setVersion(ua.getVersion());
            logApi.setMobile(ua.isMobile());
        }

        // 自定义Header信息
        logApi.setFaFrom(request.getHeader(CommonConstants.FA_FROM));
        try {
            if (StrUtil.isNotEmpty(request.getHeader(CommonConstants.FA_VERSION_CODE))) {
                logApi.setVersionCode(Long.parseLong(request.getHeader(CommonConstants.FA_VERSION_CODE)));
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }
        logApi.setVersionName(request.getHeader(CommonConstants.FA_VERSION_NAME));

        logApi.setHeaders(ApiLogPrivacy.headers(request));
        logApi.setCrtHost(BaseContextHandler.getIp());
        long size = request.getContentLengthLong();
        if (size < 0 && input instanceof BodyHttpServletRequestWrapper signed) size = signed.bodySize();
        if (size < 0 && input instanceof ContentCachingRequestWrapper cached) size = cached.getContentAsByteArray().length;
        logApi.setReqSize(logSize(size));
        logApi.setRequest(detail ? requestBody(input) : "");
        logApi.setRetStatus(response.getStatus());
        logApi.setResponse(output.isTruncated() ? TRUNCATED : ApiLogPrivacy.json(output.capturedBody()));
        logApi.setRetSize(logSize(output.size()));

        logApi.setDuration(System.currentTimeMillis() - startTime);

        // 获取IP地址
        IpAddr ipAddr = IpUtils.getIpAddrByApi(logApi.getCrtHost());
        if (ipAddr != null) {
            logApi.setPro(ipAddr.getPro());
            logApi.setCity(ipAddr.getCity());
            logApi.setAddr(ipAddr.getAddr());
        }

        // 取备注
        logApi.setRemark(BaseContextHandler.getLogRemark());

        try {
            logApiBiz.save(logApi);
        } catch (Exception e) {
            // 日志基础设施故障不得影响已完成的业务请求。
            log.error("保存请求日志失败", e);
        }
    }

    private static int logSize(long size) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0, size));
    }

    private static boolean isJson(String type) {
        if (type == null) return false;
        String mime = type.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return mime.equals("application/json") || mime.endsWith("+json");
    }

    private static boolean allowResponse(HttpServletRequest request, HttpServletResponse response) {
        return !Boolean.TRUE.equals(request.getAttribute("FaNoLog"))
                && !Boolean.TRUE.equals(request.getAttribute("LogNoRet"))
                && response.getHeader("Content-Disposition") == null
                && isJson(response.getContentType()) && ApiLogPrivacy.allowBody(request);
    }

    private String requestBody(HttpServletRequest input) {
        if (!isJson(input.getContentType())) return "";
        if (input instanceof BodyHttpServletRequestWrapper signed) {
            return signed.bodySize() > bodyLimit ? TRUNCATED : ApiLogPrivacy.json(signed.getBody());
        }
        if (input instanceof ContentCachingRequestWrapper cached) {
            if (Boolean.TRUE.equals(input.getAttribute("FaRequestTruncated"))) return TRUNCATED;
            return ApiLogPrivacy.json(cached.getContentAsString());
        }
        return "";
    }

    static String getRequestPath(HttpServletRequest request) {
        String requestUri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (StrUtil.isNotEmpty(contextPath) && requestUri.startsWith(contextPath)) {
            return requestUri.substring(contextPath.length());
        }
        return requestUri;
    }

    static boolean matchesSkipUrl(String uri) {
        return SKIP_URLS.stream().anyMatch(pattern -> PATH_MATCHER.match(pattern, uri));
    }

    static boolean isJobLogReadRequest(String method, String uri) {
        return ("GET".equalsIgnoreCase(method) && uri.matches("/api/base/admin/jobLog/read/\\d+"))
                || ("POST".equalsIgnoreCase(method) && uri.matches("/api/base/admin/jobLog/download/\\d+"));
    }

    static boolean isFilePreviewCredentialRequest(String uri) {
        String prefix = "/api/base/admin/fileSave/";
        return "/api/portal/fileSave/createPreviewTicket".equals(uri)
                || (prefix + "createPreviewTicket").equals(uri) || (prefix + "exchangePreviewTicket").equals(uri)
                || uri.startsWith(prefix + "getPreviewFile/") || uri.startsWith(prefix + "getPreviewDownload/")
                || uri.startsWith(prefix + "getPreviewThumbnail/");
    }

    /**
     * 过滤器销毁
     * explain:在容器中销毁当前过滤器的时候自动调用
     */
    @Override
    public void destroy() {
        log.debug("销毁过滤器!");
    }
}
