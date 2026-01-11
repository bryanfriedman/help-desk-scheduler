package hds.auth;

import javax.naming.NamingException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.struts.action.*;

public class LoginAction extends Action {
    public ActionForward execute(ActionMapping mapping,
                                 ActionForm form,
                                 HttpServletRequest request,
                                 HttpServletResponse response) throws Exception {
        LoginForm loginForm = (LoginForm) form;
        ActionErrors errors = new ActionErrors();

        try {
            AuthService.AuthResult result = new AuthService()
                .authenticate(loginForm.getUsername(), loginForm.getPassword());
            if (result == null) {
                errors.add("login", new ActionMessage("error.login.invalid"));
                saveErrors(request, errors);
                return mapping.findForward("failure");
            }

            HttpSession session = request.getSession(true);
            session.setAttribute(AuthFilter.SESSION_USER, result.getUsername());
            session.setAttribute(AuthFilter.SESSION_ROLES, result.getRoles());

            return mapping.findForward("success");
        } catch (Exception | NamingException e) {
            request.setAttribute("exception", e.getMessage());
            return mapping.findForward("failure");
        }
    }
}
