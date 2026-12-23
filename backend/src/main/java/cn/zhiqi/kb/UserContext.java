package cn.zhiqi.kb;

public record UserContext(String userId, String tenantId, String username, String role) {
    public boolean admin() {
        return "ADMIN".equalsIgnoreCase(role);
    }
}
