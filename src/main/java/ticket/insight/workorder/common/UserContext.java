package ticket.insight.workorder.common;
import ticket.insight.workorder.common.UserContext;

/** 当前请求的登录用户，由 AuthInterceptor 写入，请求结束时清理 */
public class UserContext {

    private static final ThreadLocal<Long> USER_ID = new ThreadLocal<Long>();
    private static final ThreadLocal<String> USER_ROLE = new ThreadLocal<String>();

    public static void set(Long userId, String role) {
        USER_ID.set(userId);
        USER_ROLE.set(role);
    }

    public static Long userId() {
        return USER_ID.get();
    }

    public static String role() {
        return USER_ROLE.get();
    }

    public static boolean isEngineer() {
        return "ENGINEER".equals(USER_ROLE.get());
    }

    public static boolean isCustomer() {
        return "CUSTOMER".equals(USER_ROLE.get());
    }

    public static boolean isDispatcher() {
        return "DISPATCHER".equals(USER_ROLE.get());
    }

    public static boolean isManager() {
        return "MANAGER".equals(USER_ROLE.get());
    }

    public static boolean isKbAdmin() {
        return "KB_ADMIN".equals(USER_ROLE.get());
    }

    /** 可以查看全局工单统计的角色：工程师、派单员、企业管理者 */
    public static boolean canViewStats() {
        return isEngineer() || isDispatcher() || isManager();
    }

    /** 可以查看知识库资料与已发布案例的角色：工程师、知识库管理员 */
    public static boolean canViewKb() {
        return isEngineer() || isKbAdmin();
    }

    public static void clear() {
        USER_ID.remove();
        USER_ROLE.remove();
    }
}
