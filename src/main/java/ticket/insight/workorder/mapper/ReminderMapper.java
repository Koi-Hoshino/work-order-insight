package ticket.insight.workorder.mapper;

import ticket.insight.workorder.entity.TicketReminder;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/** 工单催办提醒：管理者写入，工程师读取 */
@Mapper
public interface ReminderMapper {

    @Insert("INSERT INTO ticket_reminder (ticket_id, from_user_id, to_role, to_user_id, content, status, create_time) " +
            "VALUES (#{ticketId}, #{fromUserId}, #{toRole}, #{toUserId}, #{content}, 'UNREAD', NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(TicketReminder reminder);

    /** 工程师的提醒列表：指派给自己的，或给全体工程师的（待接单工单） */
    @Select("SELECT r.id, r.ticket_id AS ticketId, r.content, r.status, r.create_time AS createTime, " +
            "r.to_user_id AS toUserId, t.ticket_no AS ticketNo, t.device_model AS deviceModel, " +
            "t.status AS ticketStatus, u.real_name AS fromName " +
            "FROM ticket_reminder r " +
            "JOIN ticket t ON r.ticket_id = t.id " +
            "LEFT JOIN sys_user u ON r.from_user_id = u.id " +
            "WHERE (r.to_user_id = #{userId} OR (r.to_user_id IS NULL AND r.to_role = 'ENGINEER')) " +
            "ORDER BY r.status = 'UNREAD' DESC, r.id DESC LIMIT 20")
    List<Map<String, Object>> listMine(@Param("userId") Long userId);

    @Select("SELECT COUNT(*) FROM ticket_reminder " +
            "WHERE status = 'UNREAD' AND (to_user_id = #{userId} OR (to_user_id IS NULL AND to_role = 'ENGINEER'))")
    int countUnread(@Param("userId") Long userId);

    /** 只能把自己收到的提醒标为已读 */
    @Update("UPDATE ticket_reminder SET status = 'READ', read_time = NOW() " +
            "WHERE id = #{id} AND status = 'UNREAD' " +
            "AND (to_user_id = #{userId} OR (to_user_id IS NULL AND to_role = 'ENGINEER'))")
    int markRead(@Param("id") Long id, @Param("userId") Long userId);

    /** 同一工单近 10 分钟内已有未读提醒时不再重复刷屏 */
    @Select("SELECT COUNT(*) FROM ticket_reminder WHERE ticket_id = #{ticketId} AND status = 'UNREAD' " +
            "AND create_time >= DATE_SUB(NOW(), INTERVAL 10 MINUTE)")
    int countRecentUnread(@Param("ticketId") Long ticketId);
}
