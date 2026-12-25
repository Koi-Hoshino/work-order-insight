package ticket.insight.workorder.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import ticket.insight.workorder.common.BusinessException;
import ticket.insight.workorder.entity.KbCase;
import ticket.insight.workorder.entity.KbCaseReviewLog;
import ticket.insight.workorder.mapper.KbMapper;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 知识库案例审核：关单沉淀的案例先进入 PENDING，由知识库管理员审核后发布或驳回，已发布案例可下架。
 */
@Service
public class KbService {

    private static final List<String> STATUSES = Arrays.asList("PENDING", "PUBLISHED", "REJECTED", "ARCHIVED");

    @Autowired
    private KbMapper kbMapper;

    /** 审核列表 + 各状态数量 */
    public Map<String, Object> adminCases(String status, String model) {
        if (status != null && !STATUSES.contains(status)) {
            throw new BusinessException(400, "案例状态取值不合法");
        }
        List<KbCase> cases = kbMapper.listCaseForAdmin(status, model);
        if (cases != null) {
            for (KbCase c : cases) {
                c.setReviewLogs(kbMapper.listCaseReviewLogs(c.getId()));
            }
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("list", cases);
        result.put("pending", kbMapper.countCaseByStatus("PENDING"));
        result.put("published", kbMapper.countCaseByStatus("PUBLISHED"));
        result.put("rejected", kbMapper.countCaseByStatus("REJECTED"));
        result.put("archived", kbMapper.countCaseByStatus("ARCHIVED"));
        return result;
    }

    /**
     * 审核动作：
     * PENDING -> PUBLISHED（通过） / REJECTED（驳回，必须填原因）
     * PUBLISHED -> ARCHIVED（下架，必须填原因）
     * REJECTED / ARCHIVED -> PUBLISHED（重新发布）
     */
    public KbCase review(Long caseId, String action, String note, Long reviewerId) {
        KbCase kbCase = kbMapper.getCase(caseId);
        if (kbCase == null) {
            throw new BusinessException(404, "案例不存在");
        }
        String act = action == null ? "" : action.trim().toUpperCase();
        String target;
        boolean noteRequired = false;
        if ("PUBLISH".equals(act)) {
            if (!"PENDING".equals(kbCase.getStatus())
                    && !"REJECTED".equals(kbCase.getStatus())
                    && !"ARCHIVED".equals(kbCase.getStatus())) {
                throw new BusinessException(400, "当前状态不能发布");
            }
            target = "PUBLISHED";
        } else if ("REJECT".equals(act)) {
            if (!"PENDING".equals(kbCase.getStatus())) {
                throw new BusinessException(400, "只有待审核案例可以驳回");
            }
            target = "REJECTED";
            noteRequired = true;
        } else if ("UNPUBLISH".equals(act)) {
            if (!"PUBLISHED".equals(kbCase.getStatus())) {
                throw new BusinessException(400, "只有已发布案例可以下架");
            }
            target = "ARCHIVED";
            noteRequired = true;
        } else {
            throw new BusinessException(400, "不支持的审核动作");
        }
        String text = note == null ? "" : note.trim();
        if (noteRequired && text.isEmpty()) {
            throw new BusinessException(400, "请填写审核原因");
        }
        if (text.length() > 300) {
            throw new BusinessException(400, "审核备注最多 300 字");
        }
        String noteValue = text.isEmpty() ? null : text;
        kbMapper.updateCaseReview(caseId, target, reviewerId, noteValue);

        KbCaseReviewLog log = new KbCaseReviewLog();
        log.setCaseId(caseId);
        log.setAction(act);
        log.setFromStatus(kbCase.getStatus());
        log.setToStatus(target);
        log.setNote(noteValue);
        log.setReviewerId(reviewerId);
        kbMapper.insertCaseReviewLog(log);

        KbCase updated = kbMapper.getCase(caseId);
        if (updated != null) {
            updated.setReviewLogs(kbMapper.listCaseReviewLogs(caseId));
        }
        return updated;
    }
}
