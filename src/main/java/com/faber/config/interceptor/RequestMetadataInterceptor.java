package com.faber.config.interceptor;

import com.faber.core.annotation.FaLogBiz;
import com.faber.core.annotation.FaLogOpr;
import com.faber.core.annotation.FaNoLog;
import com.faber.core.annotation.LogNoRet;
import com.faber.core.enums.LogCrudEnum;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class RequestMetadataInterceptor extends AbstractInterceptor {
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        FaLogBiz biz = getMethodAnno(handler, FaLogBiz.class);
        FaLogOpr opr = getMethodAnno(handler, FaLogOpr.class);
        request.setAttribute("FaLogBiz", biz == null ? "" : biz.value());
        request.setAttribute("FaLogOpr", opr == null ? "" : opr.value());
        request.setAttribute("FaLogCrud", opr == null ? LogCrudEnum.R : opr.crud());
        request.setAttribute("FaNoLog", getMethodAnno(handler, FaNoLog.class) != null);
        request.setAttribute("LogNoRet", getMethodAnno(handler, LogNoRet.class) != null);
        return true;
    }
}
