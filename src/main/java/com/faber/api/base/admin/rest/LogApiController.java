package com.faber.api.base.admin.rest;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import com.faber.api.base.admin.biz.LogApiBiz;
import com.faber.api.base.admin.biz.LogZipService;
import com.faber.api.base.admin.entity.LogApi;
import com.faber.core.annotation.FaLogBiz;
import com.faber.core.annotation.FaLogOpr;
import com.faber.core.annotation.LogNoRet;
import com.faber.core.enums.LogCrudEnum;
import com.faber.core.vo.msg.Ret;
import com.faber.core.vo.tree.TreeNode;
import com.faber.core.web.rest.BaseController;

import java.util.List;
import java.util.Map;
import java.nio.file.Path;
import java.io.IOException;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;

/**
 * URL请求日志
 */
@FaLogBiz("请求日志")
@Controller
@RequestMapping("/api/base/admin/logApi")
public class LogApiController extends BaseController<LogApiBiz, LogApi, Long> {

    @Resource private LogZipService logZipService;

    @FaLogOpr(value = "清空日志", crud = LogCrudEnum.D)
    @LogNoRet
    @RequestMapping(value = "/deleteAll", method = RequestMethod.DELETE)
    @ResponseBody
    public Ret<Boolean> deleteAll() {
        baseBiz.deleteAll();
        return ok();
    }

    @RequestMapping(value = "/listLogFiles", method = RequestMethod.GET)
    @ResponseBody
    public Ret<List<TreeNode<Object>>> listLogFiles() {
        return ok(baseBiz.listLogFiles());
    }

    @RequestMapping(value = "/readLogFile", method = RequestMethod.GET)
    @ResponseBody
    public Ret<List<String>> readLogFile(@RequestParam String filePath, @RequestParam(defaultValue = "200") Integer lines) {
        return ok(baseBiz.readLogFile(filePath, lines));
    }

    @RequestMapping(value = "/downloadLogFile", method = RequestMethod.POST)
    @ResponseBody
    public void downloadLogFile(@RequestBody Map<String, Object> params) {
        String filePath = (String) params.get("filePath");
        baseBiz.downloadLogFile(filePath);
    }

    @PostMapping("/downloadLogZip")
    public void downloadLogZip(@RequestBody Map<String, String> params, HttpServletResponse response) throws IOException {
        Path root = Path.of("./log");
        String type = params.get("type");
        String start = params.get("startDate");
        String end = params.get("endDate");
        var files = logZipService.findFiles(root, type, start, end);
        String filename = "logs-" + type + "-" + start + "-" + end + ".zip";
        response.setContentType("application/zip");
        response.setHeader("Content-Disposition", "attachment; filename=" + filename);
        response.setHeader("fa-filename", filename);
        logZipService.writeZip(root, files, response.getOutputStream());
    }

}
