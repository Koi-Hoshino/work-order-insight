package ticket.insight.workorder.controller;

import ticket.insight.workorder.common.Result;
import ticket.insight.workorder.common.UserContext;
import ticket.insight.workorder.service.ReminderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** 工单催办提醒：管理者发起，工程师接收 */
@RestController
@RequestMapping("/api")
public class ReminderController {

    @Autowired
    private ReminderService reminderService;

    /** 企业管理者在“工单监督”里催办，工程师会在铃铛里收到提醒 */
    @PostMapping("/tickets/{id}/remind")
    public Result<Map<String, Object>> remind(@PathVariable Long id,
                                              @RequestBody(required = false) Map<String, Object> body) {
        if (!UserContext.isManager()) {
            return Result.fail(403, "只有企业管理者可以发起提醒");
        }
        Object content = body == null ? null : body.get("content");
        return Result.success(reminderService.remind(id, UserContext.userId(),
                content == null ? null : String.valueOf(content)));
    }

    /** 工程师查看自己收到的提醒 */
    @GetMapping("/reminders/mine")
    public Result<Map<String, Object>> mine() {
        if (!UserContext.isEngineer()) {
            return Result.fail(403, "只有售后工程师可以查看提醒");
        }
        return Result.success(reminderService.mine(UserContext.userId()));
    }

    /** 标记提醒已读 */
    @PostMapping("/reminders/{id}/read")
    public Result<Boolean> read(@PathVariable Long id) {
        if (!UserContext.isEngineer()) {
            return Result.fail(403, "只有售后工程师可以处理提醒");
        }
        reminderService.markRead(id, UserContext.userId());
        return Result.success(true);
    }
}
