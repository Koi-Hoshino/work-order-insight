package ticket.insight.workorder.controller;

import ticket.insight.workorder.common.Result;
import ticket.insight.workorder.common.TokenStore;
import ticket.insight.workorder.entity.SysUser;
import ticket.insight.workorder.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AuthController {

    @Autowired
    private SysUserMapper sysUserMapper;
    @Autowired
    private TokenStore tokenStore;

    /** 登录：校验账号密码后签发凭证，后续请求放在 X-Token 头里 */
    @PostMapping("/login")
    public Result<Map<String, Object>> login(@RequestBody Map<String, String> body) {
        String username = body.get("username");
        String password = body.get("password");
        SysUser user = sysUserMapper.login(username, password);
        if (user == null) {
            return Result.fail(401, "账号或密码错误");
        }
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("id", user.getId());
        data.put("username", user.getUsername());
        data.put("realName", user.getRealName());
        data.put("role", user.getRole());
        data.put("token", tokenStore.issue(user));
        return Result.success(data);
    }

    /** 退出登录：服务端作废当前凭证 */
    @PostMapping("/logout")
    public Result<Boolean> logout(@RequestHeader(value = "X-Token", required = false) String token) {
        tokenStore.revoke(token);
        return Result.success(true);
    }
}
