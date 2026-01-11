package hds.auth;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

public class AuthFilter implements Filter {
    public static final String SESSION_USER = "authUser";
    public static final String SESSION_ROLES = "authRoles";

    @Override
    public void init(FilterConfig filterConfig) {
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest) || !(response instanceof HttpServletResponse)) {
            chain.doFilter(request, response);
            return;
        }

        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        String path = httpRequest.getRequestURI();
        String contextPath = httpRequest.getContextPath();
        if (contextPath != null && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }

        if (isPublicPath(path)) {
            chain.doFilter(request, response);
            return;
        }

        HttpSession session = httpRequest.getSession(false);
        if (session == null) {
            redirectToLogin(httpRequest, httpResponse);
            return;
        }

        String user = (String) session.getAttribute(SESSION_USER);
        @SuppressWarnings("unchecked")
        Set<String> roles = (Set<String>) session.getAttribute(SESSION_ROLES);
        if (user == null) {
            redirectToLogin(httpRequest, httpResponse);
            return;
        }

        if (roles == null) {
            roles = new HashSet<String>();
        }

        AuthRequestWrapper wrapped = new AuthRequestWrapper(httpRequest, user, roles);
        chain.doFilter(wrapped, response);
    }

    @Override
    public void destroy() {
    }

    private boolean isPublicPath(String path) {
        return path == null
            || "/login.jsp".equals(path)
            || "/loginform.jsp".equals(path)
            || "/loginError.jsp".equals(path)
            || "/error.jsp".equals(path)
            || "/login.do".equals(path)
            || path.startsWith("/assets/")
            || path.startsWith("/images/")
            || path.startsWith("/css/")
            || path.startsWith("/js/");
    }

    private void redirectToLogin(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String contextPath = request.getContextPath();
        if (contextPath == null) {
            contextPath = "";
        }
        response.sendRedirect(response.encodeRedirectURL(contextPath + "/login.jsp"));
    }
}
