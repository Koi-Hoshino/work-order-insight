package ticket.insight.workorder.mapper;

import ticket.insight.workorder.entity.ConfirmRecord;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/** 记录类表：人工确认记录 + AI 调用日志 */
@Mapper
public interface RecordMapper {

    @Insert("INSERT INTO ai_confirm (ticket_id, cause_text, verdict, engineer_id, create_time) " +
            "VALUES (#{ticketId}, #{causeText}, #{verdict}, #{engineerId}, NOW())")
    int insertConfirm(ConfirmRecord record);

    @Select("SELECT * FROM ai_confirm WHERE ticket_id = #{ticketId} ORDER BY id ASC")
    List<ConfirmRecord> listConfirm(@Param("ticketId") Long ticketId);

    /** 同一工单里的同一条候选原因是否已经有判断记录 */
    @Select("SELECT COUNT(*) FROM ai_confirm WHERE ticket_id = #{ticketId} AND cause_text = #{causeText}")
    int countByCause(@Param("ticketId") Long ticketId, @Param("causeText") String causeText);

    /** 已经判断过的原因再次点击视为改判，更新原记录而不是新增 */
    @Update("UPDATE ai_confirm SET verdict = #{verdict}, engineer_id = #{engineerId}, create_time = NOW() " +
            "WHERE ticket_id = #{ticketId} AND cause_text = #{causeText}")
    int updateConfirm(@Param("ticketId") Long ticketId,
                      @Param("causeText") String causeText,
                      @Param("verdict") String verdict,
                      @Param("engineerId") Long engineerId);

    @Insert("INSERT INTO ai_log (ticket_id, ai_type, model_name, request_text, response_text, cost_ms, create_time) " +
            "VALUES (#{ticketId}, #{aiType}, #{modelName}, #{requestText}, #{responseText}, #{costMs}, NOW())")
    int insertAiLog(@Param("ticketId") Long ticketId,
                    @Param("aiType") String aiType,
                    @Param("modelName") String modelName,
                    @Param("requestText") String requestText,
                    @Param("responseText") String responseText,
                    @Param("costMs") Integer costMs);

    /** 人工判断总条数，作为建议采纳率的分母 */
    @Select("SELECT COUNT(*) FROM ai_confirm")
    int countConfirm();

    /** 判定为“符合”的条数，作为建议采纳率的分子 */
    @Select("SELECT COUNT(*) FROM ai_confirm WHERE verdict = 'MATCH'")
    int countMatch();

    /**
     * 按设备型号汇总人工判断结果：AI 给的建议在哪些型号上准、哪些型号上不准。
     * 只统计已经有人工判断的记录，没有判断的工单不参与，避免把“没看”算成“不符”。
     */
    @Select("SELECT COALESCE(t.device_model, '未填写型号') AS model, " +
            "SUM(CASE WHEN c.verdict = 'MATCH' THEN 1 ELSE 0 END) AS matchCnt, " +
            "SUM(CASE WHEN c.verdict = 'MISMATCH' THEN 1 ELSE 0 END) AS mismatchCnt, " +
            "SUM(CASE WHEN c.verdict = 'UNKNOWN' THEN 1 ELSE 0 END) AS unknownCnt, " +
            "COUNT(*) AS total " +
            "FROM ai_confirm c JOIN ticket t ON c.ticket_id = t.id " +
            "GROUP BY COALESCE(t.device_model, '未填写型号') ORDER BY total DESC")
    List<Map<String, Object>> countVerdictByModel();

    /** 智能整理过的工单数，闭环图“智能整理”节点用 */
    @Select("SELECT COUNT(*) FROM ticket WHERE ai_summary IS NOT NULL AND ai_summary <> ''")
    int countParsed();

    /** 生成过带引用建议的工单数，闭环图“手册命中”节点用 */
    @Select("SELECT COUNT(DISTINCT ticket_id) FROM ai_log WHERE ai_type = 'DIAGNOSE'")
    int countDiagnosed();

    /** 关单时沉淀的案例数，闭环图“关单沉淀”节点用 */
    @Select("SELECT COUNT(*) FROM kb_case WHERE source_ticket_id IS NOT NULL")
    int countCaseFromTicket();

    /**
     * 知识盲区素材：型号 × 报警码 上被判定“不符合 / 无法判断”的条数。
     * 只取有人工判断的组合，没有判断过的不算盲区。
     */
    @Select("SELECT COALESCE(t.device_model, '未填写型号') AS model, " +
            "COALESCE(t.alarm_code, '无报警码') AS alarm, " +
            "SUM(CASE WHEN c.verdict <> 'MATCH' THEN 1 ELSE 0 END) AS bad, " +
            "COUNT(*) AS total " +
            "FROM ai_confirm c JOIN ticket t ON c.ticket_id = t.id " +
            "GROUP BY COALESCE(t.device_model, '未填写型号'), COALESCE(t.alarm_code, '无报警码')")
    List<Map<String, Object>> listBlindSpots();

    /** AI 调用留痕：只取摘要，避免把整段返回塞给前端 */
    @Select("SELECT id, ai_type AS aiType, model_name AS modelName, " +
            "LEFT(request_text, 160) AS requestText, LEFT(response_text, 400) AS responseText, " +
            "cost_ms AS costMs, create_time AS createTime " +
            "FROM ai_log WHERE ticket_id = #{ticketId} ORDER BY id DESC")
    List<Map<String, Object>> listAiLog(@Param("ticketId") Long ticketId);
}
