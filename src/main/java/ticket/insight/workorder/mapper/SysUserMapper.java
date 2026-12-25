package ticket.insight.workorder.mapper;

import ticket.insight.workorder.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface SysUserMapper {

    @Select("SELECT * FROM sys_user WHERE username = #{username} AND password = #{password}")
    SysUser login(@Param("username") String username, @Param("password") String password);

    @Select("SELECT * FROM sys_user WHERE id = #{id}")
    SysUser findById(@Param("id") Long id);

    /** 派单员下拉列表：所有售后工程师及当前处理中工单数 */
    @Select("SELECT u.id, u.username, u.real_name AS realName, " +
            "(SELECT COUNT(*) FROM ticket t WHERE t.engineer_id = u.id AND t.status = 'PROCESSING') AS processingCount " +
            "FROM sys_user u WHERE u.role = 'ENGINEER' ORDER BY u.id ASC")
    List<Map<String, Object>> listEngineers();
}
