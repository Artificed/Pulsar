package tpa.network.bookingservice.infrastructure.adapter.in.mcp;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class CurrentUser {

    public String id() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }
}
