package ticket.insight.workorder.mapper;

import ticket.insight.workorder.entity.TicketImage;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface TicketImageMapper {

    @Insert("INSERT INTO ticket_image(ticket_id, file_name, original_name, size_kb, uploader_id) "
            + "VALUES(#{ticketId}, #{fileName}, #{originalName}, #{sizeKb}, #{uploaderId})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(TicketImage image);

    @Select("SELECT i.id, i.ticket_id AS ticketId, i.file_name AS fileName, i.original_name AS originalName, "
            + "i.size_kb AS sizeKb, i.uploader_id AS uploaderId, i.create_time AS createTime, "
            + "u.real_name AS uploaderName "
            + "FROM ticket_image i LEFT JOIN sys_user u ON i.uploader_id = u.id "
            + "WHERE i.ticket_id = #{ticketId} ORDER BY i.id DESC")
    List<TicketImage> listByTicket(@Param("ticketId") Long ticketId);

    @Select("SELECT * FROM ticket_image WHERE id = #{id}")
    TicketImage getById(@Param("id") Long id);

    @org.apache.ibatis.annotations.Delete("DELETE FROM ticket_image WHERE id = #{id}")
    int delete(@Param("id") Long id);
}
