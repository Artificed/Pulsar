package tpa.network.authservice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tpa.network.authservice.domain.exception.ServiceUnavailableException;
import tpa.network.authservice.domain.port.out.UserServicePort;
import tpa.network.authservice.domain.port.out.UserServicePort.UserDto;

import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class LoginErrorsTest {

    private static final String HASH = "$2a$10$py6GcMfLnOXGoMV3CBpRiuBGo9AsbKD0aaPn684fmXjrkWqKyh50y";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private UserServicePort users;

    @Test
    void namesTheMissingFields() throws Exception {
        login("{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.statusCode").value(400))
                .andExpect(jsonPath("$.message").value("Email is required, Password is required"));
    }

    @Test
    void refusesBrokenJson() throws Exception {
        login("{bad").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Bad Request"));
    }

    @ParameterizedTest
    @CsvSource({"GET,/auth/login,405", "POST,/auth/nothing,404", "POST,/auth/login/,404"})
    void doesNotBlameItselfForAWrongAddress(String method, String path, int status) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(method), path)).andExpect(status().is(status));
    }

    @Test
    void doesNotTellWhetherAnEmailHasAnAccount() throws Exception {
        when(users.getUserByEmail("maya@example.com")).thenReturn(Optional.of(new UserDto("1", "Maya", "maya@example.com", HASH)));
        when(users.getUserByEmail("nobody@example.com")).thenReturn(Optional.empty());

        for (var email : new String[]{"maya@example.com", "nobody@example.com"}) {
            login("{\"email\": \"%s\", \"password\": \"wrong\"}".formatted(email))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Invalid Credentials"));
        }
    }

    @Test
    void answers503WhenUserServiceIsDown() throws Exception {
        when(users.getUserByEmail("maya@example.com")).thenThrow(new ServiceUnavailableException("user-service", new RuntimeException()));

        login("{\"email\": \"maya@example.com\", \"password\": \"Password12345!\"}").andExpect(status().isServiceUnavailable());
    }

    private ResultActions login(String body) throws Exception {
        return mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
