package hds.auth;

import java.security.Principal;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

public class AuthRequestWrapper extends HttpServletRequestWrapper {
    private final String user;
    private final Set<String> roles;

    public AuthRequestWrapper(HttpServletRequest request, String user, Set<String> roles) {
        super(request);
        this.user = user;
        this.roles = roles;
    }

    @Override
    public Principal getUserPrincipal() {
        if (user == null) {
            return null;
        }
        return () -> user;
    }

    @Override
    public String getRemoteUser() {
        return user;
    }

    @Override
    public boolean isUserInRole(String role) {
        return roles != null && roles.contains(role);
    }
}
