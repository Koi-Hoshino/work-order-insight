package ticket.insight.workorder.mapper;

import ticket.insight.workorder.entity.Ticket;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

@Mapper
public interface TicketMapper {

    /** 列表：连表带出客户名与工程师名，支持状态、关键词、客户、工程师筛选，并做物理分页 */
    @Select("<script>" +
            "SELECT t.*, c.real_name AS customerName, e.real_name AS engineerName " +
            "FROM ticket t " +
            "LEFT JOIN sys_user c ON t.customer_id = c.id " +
            "LEFT JOIN sys_user e ON t.engineer_id = e.id " +
            "<where>" +
            "<if test='status != null'> t.status = #{status} </if>" +
            "<if test='keyword != null'> AND (t.raw_desc LIKE CONCAT('%', #{keyword}, '%') " +
            "OR t.ticket_no LIKE CONCAT('%', #{keyword}, '%') " +
            "OR t.device_model LIKE CONCAT('%', #{keyword}, '%')) </if>" +
            "<if test='customerId != null'> AND t.customer_id = #{customerId} </if>" +
            "<if test='engineerId != null'> AND t.engineer_id = #{engineerId} </if>" +
            "</where>" +
            "ORDER BY t.id DESC LIMIT #{offset}, #{pageSize}" +
            "</script>")
    List<Ticket> list(@Param("status") String status,
                      @Param("keyword") String keyword,
                      @Param("customerId") Long customerId,
                      @Param("engineerId") Long engineerId,
                      @Param("offset") int offset,
                      @Param("pageSize") int pageSize);

    /** 同样筛选条件下的总数，用于前端分页器 */
    @Select("<script>" +
            "SELECT COUNT(*) FROM ticket t " +
            "<where>" +
            "<if test='status != null'> t.status = #{status} </if>" +
            "<if test='keyword != null'> AND (t.raw_desc LIKE CONCAT('%', #{keyword}, '%') " +
            "OR t.ticket_no LIKE CONCAT('%', #{keyword}, '%') " +
            "OR t.device_model LIKE CONCAT('%', #{keyword}, '%')) </if>" +
            "<if test='customerId != null'> AND t.customer_id = #{customerId} </if>" +
            "<if test='engineerId != null'> AND t.engineer_id = #{engineerId} </if>" +
            "</where>" +
            "</script>")
    long count(@Param("status") String status,
               @Param("keyword") String keyword,
               @Param("customerId") Long customerId,
               @Param("engineerId") Long engineerId);


    @Select("SELECT t.*, c.real_name AS customerName, e.real_name AS engineerName " +
            "FROM ticket t " +
            "LEFT JOIN sys_user c ON t.customer_id = c.id " +
            "LEFT JOIN sys_user e ON t.engineer_id = e.id " +
            "WHERE t.id = #{id}")
    Ticket findById(@Param("id") Long id);

    @Insert("INSERT INTO ticket (ticket_no, customer_id, device_model, alarm_code, raw_desc, risk_level, risk_reason, status, create_time) " +
            "VALUES (#{ticketNo}, #{customerId}, #{deviceModel}, #{alarmCode}, #{rawDesc}, #{riskLevel}, #{riskReason}, 'PENDING', NOW())")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Ticket ticket);

    /**
     * AI 结构化结果回写：模型没抽到的字段（null）不覆盖客户已填内容；
     * 已判定为高风险的工单不会因重新整理降为低风险；风险重算后人工核实结论作废。
     */
    @Update("UPDATE ticket SET device_model = IFNULL(#{deviceModel}, device_model), " +
            "alarm_code = IFNULL(#{alarmCode}, alarm_code), " +
            "ai_summary = #{aiSummary}, " +
            "risk_reason = IF(risk_level = 'HIGH' AND #{riskLevel} = 'LOW', risk_reason, #{riskReason}), " +
            "risk_level = IF(risk_level = 'HIGH' AND #{riskLevel} = 'LOW', 'HIGH', #{riskLevel}), " +
            "risk_verified = 0, risk_verify_note = NULL WHERE id = #{id}")
    int updateParse(@Param("id") Long id,
                    @Param("deviceModel") String deviceModel,
                    @Param("alarmCode") String alarmCode,
                    @Param("aiSummary") String aiSummary,
                    @Param("riskLevel") String riskLevel,
                    @Param("riskReason") String riskReason);

    /** 保存最近一次 AI 辅助诊断结果，刷新详情时仍可回显 */
    @Update("UPDATE ticket SET diagnosis_json = #{diagnosisJson} WHERE id = #{id}")
    int updateDiagnosis(@Param("id") Long id, @Param("diagnosisJson") String diagnosisJson);

    /** 工程师复核风险：标记已核实并记录判断依据 */
    @Update("UPDATE ticket SET risk_verified = #{verified}, risk_verify_note = #{note} WHERE id = #{id}")
    int updateRiskVerify(@Param("id") Long id, @Param("verified") Integer verified, @Param("note") String note);

    /** 接单：只有待接单状态才能被接，避免两人同时抢同一单 */
    @Update("UPDATE ticket SET engineer_id = #{engineerId}, status = 'PROCESSING', claim_time = NOW() " +
            "WHERE id = #{id} AND status = 'PENDING'")
    int claim(@Param("id") Long id, @Param("engineerId") Long engineerId);

    /** 派单：派单员把待接单工单指派给指定工程师，状态转为处理中 */
    @Update("UPDATE ticket SET engineer_id = #{engineerId}, status = 'PROCESSING', claim_time = NOW() " +
            "WHERE id = #{id} AND status = 'PENDING'")
    int dispatch(@Param("id") Long id, @Param("engineerId") Long engineerId);

    /** 关单：写入人工确认的根因与措施 */
    @Update("UPDATE ticket SET root_cause = #{rootCause}, solution = #{solution}, status = 'CLOSED', close_time = NOW() " +
            "WHERE id = #{id}")
    int finish(@Param("id") Long id,
               @Param("rootCause") String rootCause,
               @Param("solution") String solution);

    @Select("SELECT COUNT(*) FROM ticket WHERE status = #{status}")
    int countByStatus(@Param("status") String status);

    @Select("SELECT COUNT(*) FROM ticket")
    int countAll();

    /** 平均处理时长（小时），只统计已关闭工单 */
    @Select("SELECT IFNULL(AVG(TIMESTAMPDIFF(MINUTE, create_time, close_time)) / 60, 0) " +
            "FROM ticket WHERE status = 'CLOSED'")
    Double avgHandleHours();

    /** 看板：按设备型号统计工单数 */
    @Select("SELECT device_model AS name, COUNT(*) AS cnt FROM ticket " +
            "WHERE device_model IS NOT NULL AND device_model <> '' " +
            "GROUP BY device_model ORDER BY cnt DESC, name ASC LIMIT 8")
    List<Map<String, Object>> countByModel();

    /** 看板：高频报警码 Top 8 */
    @Select("SELECT alarm_code AS name, COUNT(*) AS cnt FROM ticket " +
            "WHERE alarm_code IS NOT NULL AND alarm_code <> '' " +
            "GROUP BY alarm_code ORDER BY cnt DESC, name ASC LIMIT 8")
    List<Map<String, Object>> countByAlarm();

    /** 看板：近 7 天每日新增工单数 */
    @Select("SELECT DATE_FORMAT(create_time, '%Y-%m-%d') AS day, COUNT(*) AS cnt FROM ticket " +
            "WHERE create_time >= DATE_SUB(CURDATE(), INTERVAL 6 DAY) " +
            "GROUP BY DATE_FORMAT(create_time, '%Y-%m-%d') ORDER BY day ASC")
    List<Map<String, Object>> dailyCount();

    /**
     * 看板：故障归因流向素材。
     * 取已关单且带型号、报警码的工单，关联关单时沉淀的案例，用于绘制“型号 → 报警码 → 根因分类”桑基图。
     */
    @Select("SELECT t.device_model AS model, t.alarm_code AS alarm, c.cause AS cause " +
            "FROM ticket t JOIN kb_case c ON c.source_ticket_id = t.id " +
            "WHERE t.status = 'CLOSED' AND t.device_model IS NOT NULL AND t.device_model <> '' " +
            "AND t.alarm_code IS NOT NULL AND t.alarm_code <> '' AND c.cause IS NOT NULL AND c.cause <> ''")
    List<Map<String, Object>> listCauseFlow();

    /** 看板：高风险工单数 */
    @Select("SELECT COUNT(*) FROM ticket WHERE risk_level = 'HIGH'")
    int countHighRisk();

    /**
     * 看板：阶段耗时素材。
     * 只取接单、关单时间齐全的已关单工单，三段耗时按分钟返回小数，避免整数截断把小样本压成 0。
     */
    @Select("SELECT TIMESTAMPDIFF(SECOND, create_time, claim_time) / 60.0 AS waitMin, " +
            "TIMESTAMPDIFF(SECOND, claim_time, close_time) / 60.0 AS handleMin, " +
            "TIMESTAMPDIFF(SECOND, create_time, close_time) / 60.0 AS totalMin " +
            "FROM ticket " +
            "WHERE status = 'CLOSED' AND claim_time IS NOT NULL AND close_time IS NOT NULL")
    List<Map<String, Object>> listStageDurations();
}
