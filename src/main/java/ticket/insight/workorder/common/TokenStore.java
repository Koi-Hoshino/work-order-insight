package ticket.insight.workorder.common;

import ticket.insight.workorder.entity.SysUser;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录凭证。教学版放在进程内存，重启后全部失效需要重新登录；
 * 生产环境应换成 Redis 或 JWT，这里不额外引入依赖。
 */
@Component
public class TokenStore {

    private final Map<String, SysUser> tokens = new ConcurrentHashMap<String, SysUser>();

    public String issue(SysUser user) {
        String token = UUID.randomUUID().toString().replace("-", "");
        tokens.put(token, user);
        return token;
    }

    public SysUser resolve(String token) {
        return token == null ? null : tokens.get(token);
    }

    public void revoke(String token) {
        if (token != null) {
            tokens.remove(token);
        }
    }
}
