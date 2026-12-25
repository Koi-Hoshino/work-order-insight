package ticket.insight.workorder.controller;

import ticket.insight.workorder.common.Result;
import ticket.insight.workorder.common.UserContext;
import ticket.insight.workorder.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class UserController {

    @Autowired
    private SysUserMapper sysUserMapper;

    /** 派单员选择工程师时使用：返回工程师列表与当前处理中工单数 */
    @GetMapping("/engineers")
    public Result<List<Map<String, Object>>> engineers() {
        if (!UserContext.isDispatcher()) {
            return Result.fail(403, "只有派单员可以查看工程师列表");
        }
        return Result.success(sysUserMapper.listEngineers());
    }
}
