package ticket.insight.workorder.mapper;

import ticket.insight.workorder.entity.KbCase;
import ticket.insight.workorder.entity.KbCaseReviewLog;
import ticket.insight.workorder.entity.KbChunk;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface KbMapper {

    /** 不传型号时返回全部片段，由 Service 侧按关键词打分排序 */
    @Select("<script>SELECT * FROM kb_chunk " +
            "<where><if test='model != null'> device_model = #{model} OR device_model = '通用' </if></where>" +
            "</script>")
    List<KbChunk> listChunk(@Param("model") String model);

    @Select("SELECT * FROM kb_chunk WHERE id = #{id}")
    KbChunk getChunk(@Param("id") Long id);

    /** 工程师侧只检索已发布案例 */
    @Select("<script>SELECT * FROM kb_case WHERE status = 'PUBLISHED' " +
            "<if test='model != null'> AND device_model = #{model} </if>" +
            "ORDER BY id DESC</script>")
    List<KbCase> listCase(@Param("model") String model);

    /** 知识库管理员审核列表：可按状态、型号筛选，带审核人与来源工单号 */
    @Select("<script>SELECT c.*, u.real_name AS reviewerName, t.ticket_no AS sourceTicketNo " +
            "FROM kb_case c " +
            "LEFT JOIN sys_user u ON c.reviewed_by = u.id " +
            "LEFT JOIN ticket t ON c.source_ticket_id = t.id " +
            "<where>" +
            "<if test='status != null'> c.status = #{status} </if>" +
            "<if test='model != null'> AND c.device_model = #{model} </if>" +
            "</where>" +
            "ORDER BY c.id DESC</script>")
    List<KbCase> listCaseForAdmin(@Param("status") String status, @Param("model") String model);

    @Select("SELECT * FROM kb_case WHERE id = #{id}")
    KbCase getCase(@Param("id") Long id);

    /** 关单沉淀的案例先进入待审核状态 */
    @Insert("INSERT INTO kb_case (device_model, symptom, cause, solution, source_ticket_id, status, create_time) " +
            "VALUES (#{deviceModel}, #{symptom}, #{cause}, #{solution}, #{sourceTicketId}, 'PENDING', NOW())")
    int insertCase(KbCase kbCase);

    @Update("UPDATE kb_case SET status = #{status}, reviewed_by = #{reviewedBy}, " +
            "reviewed_at = NOW(), review_note = #{reviewNote} WHERE id = #{id}")
    int updateCaseReview(@Param("id") Long id, @Param("status") String status,
                         @Param("reviewedBy") Long reviewedBy, @Param("reviewNote") String reviewNote);

    /** 记录一次审核操作，保留完整流转历史 */
    @Insert("INSERT INTO kb_case_review_log (case_id, action, from_status, to_status, note, reviewer_id, create_time) " +
            "VALUES (#{caseId}, #{action}, #{fromStatus}, #{toStatus}, #{note}, #{reviewerId}, NOW())")
    int insertCaseReviewLog(KbCaseReviewLog log);

    /** 按时间顺序列出某条案例的审核历史，带审核人姓名 */
    @Select("SELECT l.*, u.real_name AS reviewerName " +
            "FROM kb_case_review_log l " +
            "LEFT JOIN sys_user u ON l.reviewer_id = u.id " +
            "WHERE l.case_id = #{caseId} ORDER BY l.id ASC")
    List<KbCaseReviewLog> listCaseReviewLogs(@Param("caseId") Long caseId);

    @Select("SELECT COUNT(*) FROM kb_case WHERE status = 'PUBLISHED'")
    int countCases();

    @Select("SELECT COUNT(*) FROM kb_case WHERE status = #{status}")
    int countCaseByStatus(@Param("status") String status);

    @Select("SELECT COUNT(*) FROM kb_chunk")
    int countChunks();
}
