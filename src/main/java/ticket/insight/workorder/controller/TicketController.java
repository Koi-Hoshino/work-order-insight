package ticket.insight.workorder.controller;

import ticket.insight.workorder.common.Result;
import ticket.insight.workorder.common.UserContext;
import ticket.insight.workorder.entity.Ticket;
import ticket.insight.workorder.entity.TicketImage;
import ticket.insight.workorder.service.AiService;
import ticket.insight.workorder.service.ImageService;
import ticket.insight.workorder.service.TicketService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class TicketController {

    @Autowired
    private TicketService ticketService;
    @Autowired
    private AiService aiService;
    @Autowired
    private ImageService imageService;

    /** 工单列表：客户强制只看自己；工程师可选只看自己接的单 */
    @GetMapping("/tickets")
    public Result<Map<String, Object>> list(@RequestParam(required = false) String status,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) Long customerId,
                                            @RequestParam(required = false) Boolean mine,
                                            @RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "10") int pageSize) {
        Long engineerId = null;
        if (UserContext.isCustomer()) {
            customerId = UserContext.userId();
        } else if (UserContext.isDispatcher() || UserContext.isManager()) {
            // 派单员看工单池用于派单，企业管理者只读监督全量工单
            customerId = null;
        } else {
            customerId = null;
            if (Boolean.TRUE.equals(mine)) {
                engineerId = UserContext.userId();
            }
        }
        return Result.success(ticketService.list(status, keyword, customerId, engineerId, page, pageSize));
    }

    /** 工单详情：身份取自登录凭证，工程师视角额外带相似历史工单 */
    @GetMapping("/tickets/{id}")
    public Result<Map<String, Object>> detail(@PathVariable Long id) {
        return Result.success(ticketService.detail(id, UserContext.userId()));
    }

    /** 上传现场照片：工程师可传任意工单，报修客户只能传自己的工单 */
    @PostMapping("/tickets/{id}/images")
    public Result<List<TicketImage>> uploadImage(@PathVariable Long id,
                                                 @RequestParam("file") MultipartFile file) {
        if (!UserContext.isEngineer() && !UserContext.isCustomer()) {
            return Result.fail(403, "只有工程师或报修客户可以上传现场照片");
        }
        if (UserContext.isCustomer()) {
            // 复用详情接口的归属校验，越权会抛出 403
            ticketService.detail(id, UserContext.userId());
        }
        return Result.success(imageService.upload(id, file, UserContext.userId()));
    }

    /** 工单现场照片列表 */
    @GetMapping("/tickets/{id}/images")
    public Result<List<TicketImage>> images(@PathVariable Long id) {
        if (UserContext.isCustomer()) {
            ticketService.detail(id, UserContext.userId());
        }
        return Result.success(imageService.list(id));
    }

    /** 删除现场照片：工程师可删本单任意照片，客户只能删自己上传的 */
    @DeleteMapping("/tickets/{id}/images/{imageId}")
    public Result<List<TicketImage>> deleteImage(@PathVariable Long id, @PathVariable Long imageId) {
        if (!UserContext.isEngineer() && !UserContext.isCustomer()) {
            return Result.fail(403, "只有工程师或报修客户可以删除现场照片");
        }
        if (UserContext.isCustomer()) {
            // 复用详情接口的归属校验，越权会抛出 403
            ticketService.detail(id, UserContext.userId());
        }
        return Result.success(imageService.delete(id, imageId, UserContext.userId(), UserContext.role()));
    }

    /** 客户提交报修：报修人取自登录凭证，忽略请求体里的 customerId */
    @PostMapping("/tickets")
    public Result<Ticket> create(@RequestBody Map<String, Object> body) {
        if (!UserContext.isCustomer()) {
            return Result.fail(403, "只有客户可以提交报修");
        }
        String rawDesc = (String) body.get("rawDesc");
        String deviceModel = (String) body.get("deviceModel");
        String alarmCode = (String) body.get("alarmCode");
        return Result.success(ticketService.create(UserContext.userId(), rawDesc, deviceModel, alarmCode));
    }

    /** AI 结构化抽取 + 缺口追问，仅工程师可用 */
    @PostMapping("/tickets/{id}/parse")
    public Result<Map<String, Object>> parse(@PathVariable Long id) {
        if (!UserContext.isEngineer()) {
            return Result.fail(403, "只有工程师可以使用智能整理");
        }
        return Result.success(aiService.parse(id));
    }

    /** AI 辅助诊断，返回带引用编号的候选原因，仅工程师可用 */
    @PostMapping("/tickets/{id}/diagnose")
    public Result<Map<String, Object>> diagnose(@PathVariable Long id) {
        if (!UserContext.isEngineer()) {
            return Result.fail(403, "只有工程师可以获取排查建议");
        }
        return Result.success(aiService.diagnose(id));
    }

    /** 工程师接单：接单人取自登录凭证 */
    @PostMapping("/tickets/{id}/claim")
    public Result<Ticket> claim(@PathVariable Long id) {
        if (!UserContext.isEngineer()) {
            return Result.fail(403, "只有工程师可以接单");
        }
        return Result.success(ticketService.claim(id, UserContext.userId()));
    }

    /** 工程师复核高风险：标记已核实后收起红色警示，可传 verified=false 撤销 */
    @PostMapping("/tickets/{id}/verify-risk")
    public Result<Ticket> verifyRisk(@PathVariable Long id,
                                     @RequestBody(required = false) Map<String, Object> body) {
        if (!UserContext.isEngineer()) {
            return Result.fail(403, "只有工程师可以核实风险等级");
        }
        boolean verified = true;
        String note = null;
        if (body != null) {
            if (body.get("verified") != null) {
                verified = "true".equals(String.valueOf(body.get("verified")));
            }
            note = (String) body.get("note");
        }
        return Result.success(ticketService.verifyRisk(id, verified, note));
    }

    /** 工程师对候选原因做符合/不符合/无法判断标记 */
    @PostMapping("/tickets/{id}/confirm")
    public Result<Boolean> confirm(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        if (!UserContext.isEngineer()) {
            return Result.fail(403, "只有工程师可以判断建议");
        }
        ticketService.confirm(id, (String) body.get("causeText"), (String) body.get("verdict"), UserContext.userId());
        return Result.success(true);
    }

    /** 派单：派单员把待接单工单指派给指定工程师 */
    @PostMapping("/tickets/{id}/dispatch")
    public Result<Ticket> dispatch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        if (!UserContext.isDispatcher()) {
            return Result.fail(403, "只有派单员可以派单");
        }
        Object value = body == null ? null : body.get("engineerId");
        if (value == null) {
            return Result.fail(400, "请选择要指派的工程师");
        }
        Long engineerId;
        try {
            engineerId = Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException e) {
            return Result.fail(400, "工程师参数不合法");
        }
        return Result.success(ticketService.dispatch(id, engineerId));
    }

    /** 关单：填写根因与措施，系统自动沉淀案例 */
    @PostMapping("/tickets/{id}/finish")
    public Result<Ticket> finish(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        if (!UserContext.isEngineer()) {
            return Result.fail(403, "只有工程师可以关单");
        }
        return Result.success(ticketService.finish(id,
                (String) body.get("rootCause"), (String) body.get("solution"), UserContext.userId()));
    }

    /** 概览统计：工程师、派单员、企业管理者可看，客户不接触全局统计 */
    @GetMapping("/stats/overview")
    public Result<Map<String, Object>> overview() {
        if (!UserContext.canViewStats()) {
            return Result.fail(403, "当前角色无权查看全局统计");
        }
        return Result.success(ticketService.overview());
    }

    /** 管理看板：真实聚合统计，工程师与企业管理者可见 */
    @GetMapping("/stats/dashboard")
    public Result<Map<String, Object>> dashboard() {
        if (!UserContext.isEngineer() && !UserContext.isManager()) {
            return Result.fail(403, "当前角色无权查看管理看板");
        }
        return Result.success(ticketService.dashboard());
    }

    /** AI 建议 × 工程师结论 对照矩阵：按型号统计判断结果，数据来自人工判断记录 */
    @GetMapping("/stats/verdict-matrix")
    public Result<Map<String, Object>> verdictMatrix() {
        if (!UserContext.isEngineer() && !UserContext.isManager()) {
            return Result.fail(403, "当前角色无权查看判断结果统计");
        }
        return Result.success(ticketService.verdictMatrix());
    }

    /** AI 建议闭环：报修 → 整理 → 命中 → 判定 → 沉淀 → 回流，节点均为真实计数 */
    @GetMapping("/stats/ai-loop")
    public Result<Map<String, Object>> aiLoop() {
        if (!UserContext.isEngineer() && !UserContext.isManager()) {
            return Result.fail(403, "当前角色无权查看闭环统计");
        }
        return Result.success(ticketService.aiLoop());
    }

    /** 知识盲区：型号 × 报警码 上被判定不符合 / 无法判断的条数 */
    @GetMapping("/stats/blind-spots")
    public Result<Map<String, Object>> blindSpots() {
        if (!UserContext.isEngineer() && !UserContext.isManager()) {
            return Result.fail(403, "当前角色无权查看盲区统计");
        }
        return Result.success(ticketService.blindSpots());
    }

    /** 工单阶段耗时：等待受理 / 诊断处理 / 全流程的中位数、P90 与均值（分钟） */
    @GetMapping("/stats/stage-duration")
    public Result<Map<String, Object>> stageDuration() {
        if (!UserContext.isEngineer() && !UserContext.isManager()) {
            return Result.fail(403, "当前角色无权查看耗时统计");
        }
        return Result.success(ticketService.stageDuration());
    }
}
