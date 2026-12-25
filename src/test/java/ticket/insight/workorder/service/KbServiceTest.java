package ticket.insight.workorder.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ticket.insight.workorder.common.BusinessException;
import ticket.insight.workorder.entity.KbCase;
import ticket.insight.workorder.entity.KbCaseReviewLog;
import ticket.insight.workorder.mapper.KbMapper;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * 知识库案例审核状态机：通过、驳回、下架、重新发布及非法流转。
 */
@ExtendWith(MockitoExtension.class)
class KbServiceTest {

    @Mock
    private KbMapper kbMapper;

    @InjectMocks
    private KbService kbService;

    private KbCase kbCase(Long id, String status) {
        KbCase c = new KbCase();
        c.setId(id);
        c.setStatus(status);
        c.setDeviceModel("PX-450");
        c.setSymptom("报警 E204");
        c.setCause("色标传感器脏污");
        c.setSolution("清洁传感器");
        return c;
    }

    @Test
    @DisplayName("待审核案例可以通过并发布")
    void publishPendingCase() {
        when(kbMapper.getCase(1L)).thenReturn(kbCase(1L, "PENDING"), kbCase(1L, "PUBLISHED"));
        when(kbMapper.updateCaseReview(1L, "PUBLISHED", 7L, null)).thenReturn(1);

        KbCase result = kbService.review(1L, "PUBLISH", null, 7L);
        assertEquals("PUBLISHED", result.getStatus());
        verify(kbMapper).updateCaseReview(1L, "PUBLISHED", 7L, null);

        ArgumentCaptor<KbCaseReviewLog> captor = ArgumentCaptor.forClass(KbCaseReviewLog.class);
        verify(kbMapper).insertCaseReviewLog(captor.capture());
        KbCaseReviewLog log = captor.getValue();
        assertEquals(1L, log.getCaseId());
        assertEquals("PUBLISH", log.getAction());
        assertEquals("PENDING", log.getFromStatus());
        assertEquals("PUBLISHED", log.getToStatus());
        assertEquals(7L, log.getReviewerId());
        assertNull(log.getNote());
    }

    @Test
    @DisplayName("审核列表会带出每条案例的审核历史")
    void adminCasesAttachesReviewLogs() {
        KbCase c = kbCase(1L, "ARCHIVED");
        KbCaseReviewLog log = new KbCaseReviewLog();
        log.setId(11L);
        log.setCaseId(1L);
        log.setAction("UNPUBLISH");
        log.setFromStatus("PUBLISHED");
        log.setToStatus("ARCHIVED");
        when(kbMapper.listCaseForAdmin(null, null)).thenReturn(Collections.singletonList(c));
        when(kbMapper.listCaseReviewLogs(1L)).thenReturn(Collections.singletonList(log));
        when(kbMapper.countCaseByStatus("PENDING")).thenReturn(0);
        when(kbMapper.countCaseByStatus("PUBLISHED")).thenReturn(0);
        when(kbMapper.countCaseByStatus("REJECTED")).thenReturn(0);
        when(kbMapper.countCaseByStatus("ARCHIVED")).thenReturn(1);

        Map<String, Object> data = kbService.adminCases(null, null);
        @SuppressWarnings("unchecked")
        List<KbCase> list = (List<KbCase>) data.get("list");
        assertEquals(1, list.size());
        assertEquals(1, list.get(0).getReviewLogs().size());
        assertEquals("UNPUBLISH", list.get(0).getReviewLogs().get(0).getAction());
    }

    @Test
    @DisplayName("驳回必须填写原因")
    void rejectRequiresNote() {
        when(kbMapper.getCase(1L)).thenReturn(kbCase(1L, "PENDING"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> kbService.review(1L, "REJECT", "   ", 7L));
        assertTrue(ex.getMessage().contains("原因"));
        verify(kbMapper, never()).updateCaseReview(anyLong(), anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("待审核案例可以驳回并记录原因")
    void rejectPendingCase() {
        when(kbMapper.getCase(1L)).thenReturn(kbCase(1L, "PENDING"), kbCase(1L, "REJECTED"));
        when(kbMapper.updateCaseReview(1L, "REJECTED", 7L, "根因描述不清")).thenReturn(1);

        KbCase result = kbService.review(1L, "REJECT", " 根因描述不清 ", 7L);
        assertEquals("REJECTED", result.getStatus());
        verify(kbMapper).updateCaseReview(1L, "REJECTED", 7L, "根因描述不清");
    }

    @Test
    @DisplayName("已发布案例可以下架，必须填写原因")
    void unpublishPublishedCase() {
        when(kbMapper.getCase(1L)).thenReturn(kbCase(1L, "PUBLISHED"), kbCase(1L, "ARCHIVED"));
        when(kbMapper.updateCaseReview(1L, "ARCHIVED", 7L, "流程已更新")).thenReturn(1);

        KbCase result = kbService.review(1L, "UNPUBLISH", "流程已更新", 7L);
        assertEquals("ARCHIVED", result.getStatus());
        verify(kbMapper).updateCaseReview(1L, "ARCHIVED", 7L, "流程已更新");
    }

    @Test
    @DisplayName("未发布的案例不能下架")
    void unpublishRejectsPendingCase() {
        when(kbMapper.getCase(1L)).thenReturn(kbCase(1L, "PENDING"));

        BusinessException ex = assertThrows(BusinessException.class,
                () -> kbService.review(1L, "UNPUBLISH", "原因", 7L));
        assertTrue(ex.getMessage().contains("已发布"));
        verify(kbMapper, never()).updateCaseReview(anyLong(), anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("已驳回或已下架案例可以重新发布")
    void republishRejectedOrArchivedCase() {
        when(kbMapper.getCase(1L)).thenReturn(kbCase(1L, "ARCHIVED"), kbCase(1L, "PUBLISHED"));
        when(kbMapper.updateCaseReview(1L, "PUBLISHED", 7L, null)).thenReturn(1);

        KbCase result = kbService.review(1L, "publish", null, 7L);
        assertEquals("PUBLISHED", result.getStatus());
    }

    @Test
    @DisplayName("非法审核动作与非法状态筛选会被拒绝")
    void invalidActionAndStatusRejected() {
        when(kbMapper.getCase(1L)).thenReturn(kbCase(1L, "PENDING"));
        assertThrows(BusinessException.class, () -> kbService.review(1L, "DELETE", null, 7L));
        assertThrows(BusinessException.class, () -> kbService.adminCases("UNKNOWN", null));
    }
}
