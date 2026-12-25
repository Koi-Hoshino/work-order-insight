package ticket.insight.workorder.service;

import ticket.insight.workorder.common.BusinessException;
import ticket.insight.workorder.entity.Ticket;
import ticket.insight.workorder.entity.TicketReminder;
import ticket.insight.workorder.mapper.ReminderMapper;
import ticket.insight.workorder.mapper.TicketMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 工单催办：管理者发起提醒，工程师查看并标记已读 */
@Service
public class ReminderService {

    @Autowired
    private ReminderMapper reminderMapper;
    @Autowired
    private TicketMapper ticketMapper;

    /**
     * 发起提醒。已指派工程师的工单只提醒该工程师，
     * 待接单工单提醒全体工程师（to_user_id 为空），避免派单前没人看到。
     */
    public Map<String, Object> remind(Long ticketId, Long fromUserId, String content) {
        Ticket ticket = ticketMapper.findById(ticketId);
        if (ticket == null) {
            throw new BusinessException(404, "工单不存在");
        }
        if ("CLOSED".equals(ticket.getStatus())) {
            throw new BusinessException(400, "该工单已关闭，不需要提醒");
        }
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            text = "管理者提醒：请尽快处理工单 " + ticket.getTicketNo();
        }
        if (text.length() > 200) {
            text = text.substring(0, 200);
        }
        // 同一工单短时间内重复点击不重复发，避免工程师被弹窗刷屏
        int recent = reminderMapper.countRecentUnread(ticketId);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        if (recent > 0) {
            result.put("created", false);
            result.put("message", "该工单已有未读提醒，等工程师处理后再提醒");
            return result;
        }
        TicketReminder reminder = new TicketReminder();
        reminder.setTicketId(ticketId);
        reminder.setFromUserId(fromUserId);
        reminder.setToRole("ENGINEER");
        reminder.setToUserId(ticket.getEngineerId());
        reminder.setContent(text);
        reminderMapper.insert(reminder);

        result.put("created", true);
        result.put("id", reminder.getId());
        result.put("ticketNo", ticket.getTicketNo());
        result.put("engineerId", ticket.getEngineerId());
        result.put("engineerName", ticket.getEngineerName());
        result.put("message", ticket.getEngineerId() == null
                ? "已提醒全体工程师，待接单工单会出现在他们的铃铛里"
                : "已提醒工程师 " + ticket.getEngineerName());
        return result;
    }

    /** 当前工程师收到的提醒：未读在前，最多 20 条 */
    public Map<String, Object> mine(Long userId) {
        List<Map<String, Object>> list = reminderMapper.listMine(userId);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("list", list);
        result.put("unread", reminderMapper.countUnread(userId));
        return result;
    }

    public void markRead(Long id, Long userId) {
        reminderMapper.markRead(id, userId);
    }
}
