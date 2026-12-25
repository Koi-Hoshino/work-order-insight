package ticket.insight.workorder.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import ticket.insight.workorder.entity.SysUser;
import ticket.insight.workorder.entity.Ticket;
import ticket.insight.workorder.mapper.KbMapper;
import ticket.insight.workorder.mapper.RecordMapper;
import ticket.insight.workorder.mapper.SysUserMapper;
import ticket.insight.workorder.mapper.TicketMapper;

import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * 工单权限与状态校验：客户越权查看、非接单工程师判断/关单、未接单关单等场景。
 */
@ExtendWith(MockitoExtension.class)
class TicketServicePermissionTest {

    @Mock
    private TicketMapper ticketMapper;
    @Mock
    private RecordMapper recordMapper;
    @Mock
    private KbMapper kbMapper;
    @Mock
    private SysUserMapper sysUserMapper;
    @Mock
    private AiService aiService;
    @Mock
    private ImageService imageService;
    @Spy
    private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks
    private TicketService ticketService;

    private SysUser user(Long id, String role) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setRole(role);
        return u;
    }

    private Ticket ticket(Long id, Long customerId, Long engineerId, String status) {
        Ticket t = new Ticket();
        t.setId(id);
        t.setCustomerId(customerId);
        t.setEngineerId(engineerId);
        t.setStatus(status);
        t.setDeviceModel("PX-450");
        t.setRawDesc("换膜后持续报警 E204");
        return t;
    }

    @Test
    @DisplayName("客户不能查看其他客户的工单")
    void customerCannotViewOthersTicket() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 2L, 3L, "CLOSED"));
        when(sysUserMapper.findById(1L)).thenReturn(user(1L, "CUSTOMER"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> ticketService.detail(1L, 1L));
        assertTrue(ex.getMessage().contains("无权"));
    }

    @Test
    @DisplayName("客户查看自己的工单时不返回内部判断记录与 AI 留痕")
    void customerDetailHidesInternalData() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, 3L, "CLOSED"));
        when(sysUserMapper.findById(1L)).thenReturn(user(1L, "CUSTOMER"));

        Map<String, Object> data = ticketService.detail(1L, 1L);
        assertNotNull(data.get("ticket"));
        assertFalse(data.containsKey("confirms"));
        assertFalse(data.containsKey("aiLogs"));
        assertFalse(data.containsKey("similar"));
        verify(recordMapper, never()).listConfirm(anyLong());
        verify(recordMapper, never()).listAiLog(anyLong());
    }

    @Test
    @DisplayName("工程师可以查看任意工单并拿到内部数据")
    void engineerDetailReturnsInternalData() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, 3L, "PROCESSING"));
        when(sysUserMapper.findById(3L)).thenReturn(user(3L, "ENGINEER"));
        when(recordMapper.listConfirm(1L)).thenReturn(Collections.emptyList());
        when(recordMapper.listAiLog(1L)).thenReturn(Collections.emptyList());
        when(kbMapper.listCase(null)).thenReturn(Collections.emptyList());

        Map<String, Object> data = ticketService.detail(1L, 3L);
        assertTrue(data.containsKey("confirms"));
        assertTrue(data.containsKey("aiLogs"));
        assertTrue(data.containsKey("similar"));
    }

    @Test
    @DisplayName("工程师刷新详情可以看到上次保存的诊断建议")
    void engineerDetailReturnsPersistedDiagnosis() {
        Ticket t = ticket(1L, 1L, 3L, "PROCESSING");
        t.setDiagnosisJson("{\"aiAvailable\":true,\"causes\":[{\"cause\":\"色标传感器脏污\",\"evidence\":[1]}],"
                + "\"generatedAt\":\"2026-12-23 10:00:00\"}");
        when(ticketMapper.findById(1L)).thenReturn(t);
        when(sysUserMapper.findById(3L)).thenReturn(user(3L, "ENGINEER"));
        when(recordMapper.listConfirm(1L)).thenReturn(Collections.emptyList());
        when(recordMapper.listAiLog(1L)).thenReturn(Collections.emptyList());
        when(kbMapper.listCase(null)).thenReturn(Collections.emptyList());

        Map<String, Object> data = ticketService.detail(1L, 3L);
        assertTrue(data.containsKey("diagnosis"));
        @SuppressWarnings("unchecked")
        Map<String, Object> diagnosis = (Map<String, Object>) data.get("diagnosis");
        assertEquals(Boolean.TRUE, diagnosis.get("aiAvailable"));
        assertEquals("2026-12-23 10:00:00", diagnosis.get("generatedAt"));
    }

    @Test
    @DisplayName("高风险未核实时不返回已保存的历史诊断建议")
    void highRiskUnverifiedHidesPersistedDiagnosis() {
        Ticket t = ticket(1L, 1L, 3L, "PROCESSING");
        t.setRiskLevel("HIGH");
        t.setRiskVerified(0);
        t.setDiagnosisJson("{\"aiAvailable\":true,\"causes\":[{\"cause\":\"旧建议\",\"evidence\":[1]}]}");
        when(ticketMapper.findById(1L)).thenReturn(t);
        when(sysUserMapper.findById(3L)).thenReturn(user(3L, "ENGINEER"));
        when(recordMapper.listConfirm(1L)).thenReturn(Collections.emptyList());
        when(recordMapper.listAiLog(1L)).thenReturn(Collections.emptyList());
        when(kbMapper.listCase(null)).thenReturn(Collections.emptyList());

        Map<String, Object> data = ticketService.detail(1L, 3L);
        assertFalse(data.containsKey("diagnosis"));
    }

    @Test
    @DisplayName("派单员可以查看工单，但拿不到内部判断记录与 AI 留痕")
    void dispatcherDetailHidesInternalData() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, null, "PENDING"));
        when(sysUserMapper.findById(5L)).thenReturn(user(5L, "DISPATCHER"));

        Map<String, Object> data = ticketService.detail(1L, 5L);
        assertNotNull(data.get("ticket"));
        assertFalse(data.containsKey("confirms"));
        assertFalse(data.containsKey("aiLogs"));
        assertFalse(data.containsKey("similar"));
    }

    @Test
    @DisplayName("企业管理者可以只读查看工单，但拿不到内部判断记录与 AI 留痕")
    void managerDetailIsReadOnlyWithoutInternalData() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, 3L, "CLOSED"));
        when(sysUserMapper.findById(6L)).thenReturn(user(6L, "MANAGER"));

        Map<String, Object> data = ticketService.detail(1L, 6L);
        assertNotNull(data.get("ticket"));
        assertFalse(data.containsKey("confirms"));
        assertFalse(data.containsKey("aiLogs"));
        assertFalse(data.containsKey("similar"));
    }

    @Test
    @DisplayName("派单员可以把待接单工单指派给售后工程师")
    void dispatcherCanAssignPendingTicket() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, null, "PENDING"),
                ticket(1L, 1L, 4L, "PROCESSING"));
        when(sysUserMapper.findById(4L)).thenReturn(user(4L, "ENGINEER"));
        when(ticketMapper.dispatch(1L, 4L)).thenReturn(1);

        Ticket result = ticketService.dispatch(1L, 4L);
        assertEquals("PROCESSING", result.getStatus());
        verify(ticketMapper).dispatch(1L, 4L);
    }

    @Test
    @DisplayName("派单目标必须是售后工程师")
    void dispatchRejectsNonEngineer() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, null, "PENDING"));
        when(sysUserMapper.findById(5L)).thenReturn(user(5L, "DISPATCHER"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> ticketService.dispatch(1L, 5L));
        assertTrue(ex.getMessage().contains("售后工程师"));
        verify(ticketMapper, never()).dispatch(anyLong(), anyLong());
    }

    @Test
    @DisplayName("已接单或已关闭的工单不能再派单")
    void dispatchRejectsNonPendingTicket() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, 3L, "PROCESSING"));
        when(sysUserMapper.findById(4L)).thenReturn(user(4L, "ENGINEER"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> ticketService.dispatch(1L, 4L));
        assertTrue(ex.getMessage().contains("待接单"));
        verify(ticketMapper, never()).dispatch(anyLong(), anyLong());
    }

    @Test
    @DisplayName("非接单工程师不能判断建议")
    void nonAssignedEngineerCannotConfirm() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, 3L, "PROCESSING"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> ticketService.confirm(1L, "色标传感器脏污", "MATCH", 4L));
        assertTrue(ex.getMessage().contains("接单工程师"));
        verify(recordMapper, never()).insertConfirm(any());
    }

    @Test
    @DisplayName("未接单的工单不能判断建议")
    void pendingTicketCannotConfirm() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, 3L, "PENDING"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> ticketService.confirm(1L, "色标传感器脏污", "MATCH", 3L));
        assertTrue(ex.getMessage().contains("处理中"));
    }

    @Test
    @DisplayName("非接单工程师不能关单")
    void nonAssignedEngineerCannotFinish() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, 3L, "PROCESSING"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> ticketService.finish(1L, "传感器脏污", "清洁传感器", 4L));
        assertTrue(ex.getMessage().contains("接单工程师"));
        verify(ticketMapper, never()).finish(anyLong(), anyString(), anyString());
        verify(kbMapper, never()).insertCase(any());
    }

    @Test
    @DisplayName("未接单的工单不能直接关单")
    void pendingTicketCannotFinish() {
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, null, "PENDING"));
        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> ticketService.finish(1L, "传感器脏污", "清洁传感器", 3L));
        assertTrue(ex.getMessage().contains("先接单"));
        verify(ticketMapper, never()).finish(anyLong(), anyString(), anyString());
    }

    @Test
    @DisplayName("接单工程师关单成功后自动沉淀案例")
    void assignedEngineerFinishCreatesCase() {
        Ticket closed = ticket(1L, 1L, 3L, "CLOSED");
        when(ticketMapper.findById(1L)).thenReturn(ticket(1L, 1L, 3L, "PROCESSING"), closed);

        Ticket result = ticketService.finish(1L, "传感器脏污", "清洁传感器", 3L);
        assertEquals("CLOSED", result.getStatus());
        verify(ticketMapper).finish(1L, "传感器脏污", "清洁传感器");
        verify(kbMapper).insertCase(any());
    }
}
