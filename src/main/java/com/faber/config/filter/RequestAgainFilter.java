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

        BodyHttpServletRequestWrapper requestWrapper = request instanceof BodyHttpServletRequestWrapper wrapped
                ? wrapped : new BodyHttpServletRequestWrapper(request);
        BodyHttpServletResponseWrapper responseWrapper = new BodyHttpServletResponseWrapper(response);
        String urlFrom = request.getHeader(CommonConstants.FA_FROM);

        // 交给下一个过滤器或servlet处理
        filterChain.doFilter(requestWrapper, responseWrapper);

        byte[] content = responseWrapper.getContent();

        //注意 此处是servletResponse 不是responseWrapper,写responseWrapper的话 依旧响应不了
        ServletOutputStream outputStream = servletResponse.getOutputStream();
        outputStream.write(content);
        outputStream.flush();

        if (Boolean.TRUE.equals(request.getAttribute("FaNoLog"))) return;
        boolean detail = "all".equalsIgnoreCase(logSaveLevel) && ApiLogPrivacy.allowBody(request);
        LogApi logApi = new LogApi();

        logApi.setBiz(StrUtil.toString(requestWrapper.getAttribute("FaLogBiz")));
        logApi.setOpr(StrUtil.toString(requestWrapper.getAttribute("FaLogOpr")));
        logApi.setOprRemark(BaseContextHandler.getLogOprRemark());
        logApi.setCrud((LogCrudEnum) requestWrapper.getAttribute("FaLogCrud"));

        logApi.setUrl(ApiLogPrivacy.route(request));
        logApi.setMethod(requestWrapper.getMethod());
        logApi.setAgent(requestWrapper.getHeader("User-Agent"));

        // 解析agent字符串
        UserAgent ua = UserAgentUtil.parse(logApi.getAgent());
        if (ua != null) {
            logApi.setOs(ua.getOs().toString());
            logApi.setBrowser(ua.getBrowser().toString());
            logApi.setVersion(ua.getVersion());
            logApi.setMobile(ua.isMobile());
        }

        // 自定义Header信息
        logApi.setFaFrom(urlFrom);
        try {
            if (StrUtil.isNotEmpty(requestWrapper.getHeader(CommonConstants.FA_VERSION_CODE))) {
                logApi.setVersionCode(Long.parseLong(requestWrapper.getHeader(CommonConstants.FA_VERSION_CODE)));
            }
        } catch (Exception e) {
            log.error(e.getMessage(), e);
        }
        logApi.setVersionName(requestWrapper.getHeader(CommonConstants.FA_VERSION_NAME));

        logApi.setHeaders(ApiLogPrivacy.headers(request));
        logApi.setCrtHost(BaseContextHandler.getIp());
        String body = requestWrapper.getBody();
        logApi.setReqSize(body.getBytes(StandardCharsets.UTF_8).length);
        logApi.setRequest(detail ? ApiLogPrivacy.json(body) : "");
        logApi.setRetStatus(responseWrapper.getStatus());
        logApi.setResponse(detail && !Boolean.TRUE.equals(request.getAttribute("LogNoRet"))
                ? ApiLogPrivacy.json(new String(content, StandardCharsets.UTF_8)) : "");
        logApi.setRetSize(content.length);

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
