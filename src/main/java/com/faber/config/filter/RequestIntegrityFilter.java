package com.faber.config.filter;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.SecureUtil;
import com.faber.core.config.filter.wrapper.BodyHttpServletRequestWrapper;
import com.faber.core.constant.CommonConstants;
import com.faber.core.constant.FaSetting;
import com.faber.core.exception.BuzzException;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 40)
public class RequestIntegrityFilter extends OncePerRequestFilter {
    private final FaSetting settings;

    public RequestIntegrityFilter(FaSetting settings) {
        this.settings = settings;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = RequestAgainFilter.getRequestPath(request);
        return !path.startsWith("/api/") || "HEAD".equalsIgnoreCase(request.getMethod())
                || RequestAgainFilter.skipWrapping(request, path)
                || !settings.getSafety().isIntact()
                || !"web".equalsIgnoreCase(request.getHeader(CommonConstants.FA_FROM));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        int timestamp = request.getIntHeader("timestamp");
        String url = request.getRequestURI();
        if (StrUtil.isNotEmpty(request.getQueryString())) url += "?" + request.getQueryString();
        String suffix = "@@" + timestamp + "@@" + settings.getSafety().getSecret();
        if (!SecureUtil.md5(url + suffix).equalsIgnoreCase(request.getHeader("us"))) {
            throw new BuzzException("请求不完整，请确认");
        }
        BodyHttpServletRequestWrapper wrapped = new BodyHttpServletRequestWrapper(request);
        String body = wrapped.getBody();
        if (!SecureUtil.md5((body.isEmpty() ? "{}" : body) + suffix).equalsIgnoreCase(request.getHeader("bs"))) {
            throw new BuzzException("请求体不完整，请确认");
        }
        chain.doFilter(wrapped, response);
    }
}
