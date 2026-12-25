package ticket.insight.workorder.controller;

import ticket.insight.workorder.common.Result;
import ticket.insight.workorder.common.UserContext;
import ticket.insight.workorder.entity.KbCase;
import ticket.insight.workorder.entity.KbChunk;
import ticket.insight.workorder.mapper.KbMapper;
import ticket.insight.workorder.service.KbService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/kb")
public class KbController {

    @Autowired
    private KbMapper kbMapper;
    @Autowired
    private KbService kbService;

    /** 知识库检索：按型号过滤 + 关键词模糊匹配 */
    @GetMapping("/search")
    public Result<List<KbChunk>> search(@RequestParam(required = false) String model,
                                        @RequestParam(required = false) String keyword) {
        if (!UserContext.canViewKb()) {
            return Result.fail(403, "只有工程师和知识库管理员可以查看内部资料");
        }
        List<KbChunk> list = kbMapper.listChunk(emptyToNull(model));
        if (keyword != null && !keyword.trim().isEmpty()) {
            String k = keyword.trim();
            list.removeIf(c -> !c.getContent().contains(k) && !c.getDocTitle().contains(k));
        }
        return Result.success(list);
    }

    /** 引用定位：点击 AI 建议里的引用编号时调用，返回原文 */
    @GetMapping("/chunk/{id}")
    public Result<KbChunk> chunk(@PathVariable Long id) {
        if (!UserContext.canViewKb()) {
            return Result.fail(403, "只有工程师和知识库管理员可以查看内部资料");
        }
        KbChunk chunk = kbMapper.getChunk(id);
        if (chunk == null) {
            return Result.fail(404, "资料片段不存在");
        }
        return Result.success(chunk);
    }

    /** 已发布案例列表：工程师与知识库管理员可查看 */
    @GetMapping("/cases")
    public Result<List<KbCase>> cases(@RequestParam(required = false) String model) {
        if (!UserContext.canViewKb()) {
            return Result.fail(403, "只有工程师和知识库管理员可以查看历史案例");
        }
        return Result.success(kbMapper.listCase(emptyToNull(model)));
    }

    /** 知识库管理员：案例审核列表（含待审核、已驳回、已下架） */
    @GetMapping("/admin/cases")
    public Result<Map<String, Object>> adminCases(@RequestParam(required = false) String status,
                                                  @RequestParam(required = false) String model) {
        if (!UserContext.isKbAdmin()) {
            return Result.fail(403, "只有知识库管理员可以审核案例");
        }
        return Result.success(kbService.adminCases(emptyToNull(status), emptyToNull(model)));
    }

    /** 知识库管理员：通过/驳回/下架/重新发布 */
    @PostMapping("/admin/cases/{id}/review")
    public Result<KbCase> review(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body) {
        if (!UserContext.isKbAdmin()) {
            return Result.fail(403, "只有知识库管理员可以审核案例");
        }
        String action = body == null || body.get("action") == null ? null : String.valueOf(body.get("action"));
        String note = body == null || body.get("note") == null ? null : String.valueOf(body.get("note"));
        return Result.success(kbService.review(id, action, note, UserContext.userId()));
    }

    private String emptyToNull(String s) {
        return (s == null || s.trim().isEmpty()) ? null : s.trim();
    }
}
