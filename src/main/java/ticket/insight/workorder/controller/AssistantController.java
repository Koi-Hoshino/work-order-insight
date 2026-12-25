package ticket.insight.workorder.controller;

import ticket.insight.workorder.common.Result;
import ticket.insight.workorder.common.UserContext;
import ticket.insight.workorder.service.AiService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 右下角小助手：基于知识库片段回答排障问题，回答里带引用编号 */
@RestController
@RequestMapping("/api/ai")
public class AssistantController {

    @Autowired
    private AiService aiService;

    @PostMapping("/chat")
    public Result<Map<String, Object>> chat(@RequestBody(required = false) Map<String, Object> body) {
        // 客户也能用小助手问自己的机器怎么处理；派单员不接触设备资料，仍然拒绝
        if (!UserContext.canViewKb() && !UserContext.isManager() && !UserContext.isCustomer()) {
            return Result.fail(403, "当前角色无权使用知识库助手");
        }
        Object q = body == null ? null : body.get("question");
        return Result.success(aiService.chat(q == null ? null : String.valueOf(q)));
    }
}
