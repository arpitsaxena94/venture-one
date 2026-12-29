package in.ventureone;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    UserDetailsService userDetailsService(@Value("${VENTURE_ADMIN_USER:admin}") String username,
            @Value("${VENTURE_ADMIN_PASSWORD:}") String password, PasswordEncoder encoder) {
        if (password == null || password.length() < 12) throw new IllegalStateException("VENTURE_ADMIN_PASSWORD must be set to at least 12 characters");
        return new InMemoryUserDetailsManager(User.withUsername(username).password(encoder.encode(password)).roles("ADMIN").build());
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http.csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/health").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/webhooks/razorpay", "/api/webhooks/stripe").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/books/reports/drive-sync").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/integrations/revenue/events").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/integrations/analytics/visitors").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/integrations/projecthub/sync").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/integrations/google-play/**", "/api/webhooks/google-play/rtdn").permitAll()
                .requestMatchers("/api/integrations/admob/**", "/api/integrations/google-ad-manager/**", "/api/integrations/unity-ads/**", "/api/integrations/applovin-max/**").permitAll()
                .requestMatchers("/api/**").authenticated()
                .anyRequest().permitAll())
            .httpBasic(basic -> basic.authenticationEntryPoint((request, response, exception) -> response.sendError(401)))
            .build();
    }
}
