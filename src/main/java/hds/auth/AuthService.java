package hds.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.HashSet;
import java.util.Set;
import javax.naming.Context;
import javax.naming.InitialContext;
import javax.naming.NamingException;
import javax.sql.DataSource;

public class AuthService {
    public AuthResult authenticate(String username, String password) throws Exception, NamingException {
        if (username == null || password == null) {
            return null;
        }

        DataSource dataSource = lookupDataSource();
        try (Connection connection = dataSource.getConnection()) {
            String storedHash = fetchPasswordHash(connection, username);
            if (storedHash == null) {
                return null;
            }

            String incomingHash = md5Hex(password);
            if (!storedHash.equalsIgnoreCase(incomingHash)) {
                return null;
            }

            Set<String> roles = fetchRoles(connection, username);
            return new AuthResult(username, roles);
        }
    }

    private DataSource lookupDataSource() throws NamingException {
        Context ctx = (Context) new InitialContext().lookup("java:comp/env");
        return (DataSource) ctx.lookup("jdbc/hds");
    }

    private String fetchPasswordHash(Connection connection, String username) throws Exception {
        try (PreparedStatement ps = connection.prepareStatement(
            "SELECT passwd FROM users WHERE username = ?")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString("passwd");
                }
                return null;
            }
        }
    }

    private Set<String> fetchRoles(Connection connection, String username) throws Exception {
        Set<String> roles = new HashSet<String>();
        try (PreparedStatement ps = connection.prepareStatement(
            "SELECT role FROM roles WHERE username = ?")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    roles.add(rs.getString("role"));
                }
            }
        }
        return roles;
    }

    private String md5Hex(String input) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("MD5");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("MD5 not available", e);
        }
        byte[] bytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append("%02x".formatted(Integer.valueOf(b & 0xff)));
        }
        return sb.toString();
    }

    public static class AuthResult {
        private final String username;
        private final Set<String> roles;

        public AuthResult(String username, Set<String> roles) {
            this.username = username;
            this.roles = roles;
        }

        public String getUsername() {
            return username;
        }

        public Set<String> getRoles() {
            return roles;
        }
    }
}
