package tpa.network.bookingservice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tpa.network.bookingservice.domain.model.booking.Booking;
import tpa.network.bookingservice.domain.port.out.command.BookingCommandRepositoryPort;
import tpa.network.bookingservice.domain.port.out.grpc.EventServicePort;
import tpa.network.bookingservice.domain.port.out.grpc.EventServicePort.UpdateSeatsResult;
import tpa.network.bookingservice.domain.port.out.grpc.UserServicePort;
import tpa.network.bookingservice.domain.port.out.query.BookingQueryRepositoryPort;
import tpa.network.bookingservice.domain.readmodel.BookingReadModel;
import tpa.network.bookingservice.domain.readmodel.EventReadModel;

import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.HttpHeaders.ORIGIN;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "jwt.secret=" + BookingAccessTest.SECRET)
@AutoConfigureMockMvc
class BookingAccessTest {

    static final String SECRET = "test-only-secret-that-is-64-characters-long-like-the-real-one-is";

    private static final String ALICE = "Bearer " + token(SECRET, "alice", "access", Duration.ofHours(1));

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private BookingQueryRepositoryPort bookingQueries;

    @MockitoBean
    private BookingCommandRepositoryPort bookingCommands;

    @MockitoBean
    private UserServicePort users;

    @MockitoBean
    private EventServicePort events;

    @ParameterizedTest
    @CsvSource({"GET,/bookings", "POST,/bookings", "GET,/bookings/1", "DELETE,/bookings/1", "POST,/mcp"})
    void refusesRequestsWithoutAToken(String method, String path) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(method), path)).andExpect(status().isUnauthorized());

        verifyNoInteractions(bookingQueries, bookingCommands, users, events);
    }

    @ParameterizedTest
    @MethodSource("badTokens")
    void refusesBadTokens(String token) throws Exception {
        mvc.perform(get("/bookings").header(AUTHORIZATION, "Bearer " + token)).andExpect(status().isUnauthorized());

        verifyNoInteractions(bookingQueries);
    }

    static Stream<String> badTokens() {
        var unsigned = encode("{\"alg\":\"none\"}") + "." + encode("{\"sub\":\"alice\",\"type\":\"access\",\"exp\":4102444800}") + ".";
        return Stream.of(
                token(SECRET, "alice", "refresh", Duration.ofHours(1)),
                token(SECRET, "alice", "access", Duration.ofHours(-1)),
                token("another-secret-with-at-least-32-characters", "alice", "access", Duration.ofHours(1)),
                unsigned
        );
    }

    @Test
    void listsOnlyTheCallersBookings() throws Exception {
        when(bookingQueries.findByUserId("alice")).thenReturn(List.of(new BookingReadModel("1", "alice", "event", 2)));

        mvc.perform(get("/bookings").header(AUTHORIZATION, ALICE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value("1"));
    }

    @Test
    void looksForASingleBookingAmongTheCallersOnly() throws Exception {
        when(bookingQueries.findByIdAndUserId("1", "alice")).thenReturn(Optional.of(new BookingReadModel("1", "alice", "event", 2)));
        when(bookingQueries.findByIdAndUserId("2", "bob")).thenReturn(Optional.of(new BookingReadModel("2", "bob", "event", 2)));

        mvc.perform(get("/bookings/1").header(AUTHORIZATION, ALICE)).andExpect(status().isOk());
        mvc.perform(get("/bookings/2").header(AUTHORIZATION, ALICE)).andExpect(status().isNotFound());
    }

    @Test
    void cancelsOnlyTheCallersBookings() throws Exception {
        when(bookingCommands.deleteByIdAndUserId("1", "alice")).thenReturn(Optional.of(Booking.create("alice", "event", 2)));
        when(events.updateSeats(eq("event"), any(), eq(-2))).thenReturn(new UpdateSeatsResult(true, 52, ""));
        when(bookingCommands.deleteByIdAndUserId("2", "bob")).thenReturn(Optional.of(Booking.create("bob", "event", 2)));

        mvc.perform(delete("/bookings/1").header(AUTHORIZATION, ALICE)).andExpect(status().isOk());
        mvc.perform(delete("/bookings/2").header(AUTHORIZATION, ALICE)).andExpect(status().isNotFound());
    }

    @Test
    void booksForTheCallerWhateverTheRequestSays() throws Exception {
        allowBookings();

        mvc.perform(post("/bookings")
                        .header(AUTHORIZATION, ALICE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"userId": "bob", "eventId": "event", "quantity": 2}"""))
                .andExpect(status().isOk());

        assertThat(insertedBooking().getUserId().getValue()).isEqualTo("alice");
    }

    @Test
    void chatBooksForTheCaller() throws Exception {
        allowBookings();

        callMcp("tools/call", """
                {"name": "createBooking", "arguments": {"eventId": "event", "quantity": 2}}""")
                .andExpect(jsonPath("$.result.isError").value(false));

        assertThat(insertedBooking().getUserId().getValue()).isEqualTo("alice");
    }

    @Test
    void chatToolsNeverAskWhoTheUserIs() throws Exception {
        callMcp("tools/list", "{}")
                .andExpect(jsonPath("$.result.tools[*].name").value(
                        containsInAnyOrder("createBooking", "deleteBooking", "getBookingById", "getMyBookings")))
                .andExpect(jsonPath("$.result.tools[*].inputSchema.properties.userId").isEmpty());
    }

    @Test
    void doesNotBlameItselfForABrokenRequest() throws Exception {
        mvc.perform(post("/bookings").header(AUTHORIZATION, ALICE).contentType(MediaType.APPLICATION_JSON).content("{bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Bad Request"));
        mvc.perform(put("/bookings").header(AUTHORIZATION, ALICE)).andExpect(status().isMethodNotAllowed());
        mvc.perform(get("/nothing").header(AUTHORIZATION, ALICE)).andExpect(status().isNotFound());
    }

    @Test
    void healthChecksNeedNoToken() throws Exception {
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
    }

    @Test
    void browsersMayAskBeforeSendingTheToken() throws Exception {
        mvc.perform(options("/bookings")
                        .header(ORIGIN, "http://localhost:3000")
                        .header(ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(ACCESS_CONTROL_REQUEST_HEADERS, "authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string(ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000"));
    }

    private void allowBookings() {
        var event = new EventReadModel("event", "Title", "", "", Instant.now().plus(Duration.ofDays(1)), 60, "", 0, 100, 50);
        when(users.existsById("alice")).thenReturn(true);
        when(events.getEventById("event")).thenReturn(Optional.of(event));
        when(events.updateSeats(eq("event"), any(), eq(2))).thenReturn(new UpdateSeatsResult(true, 48, ""));
        when(bookingCommands.insert(any())).thenAnswer(call -> call.getArgument(0));
    }

    private Booking insertedBooking() {
        var booking = ArgumentCaptor.forClass(Booking.class);
        verify(bookingCommands).insert(booking.capture());
        return booking.getValue();
    }

    private ResultActions callMcp(String method, String params) throws Exception {
        return mvc.perform(post("/mcp")
                        .header(AUTHORIZATION, ALICE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                        .content("""
                                {"jsonrpc": "2.0", "id": 1, "method": "%s", "params": %s}""".formatted(method, params)))
                .andExpect(status().isOk());
    }

    private static String token(String secret, String userId, String type, Duration validFor) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .subject(userId)
                .claim("type", type)
                .issuedAt(now.minus(Duration.ofHours(2)))
                .expiresAt(now.plus(validFor))
                .build();
        return NimbusJwtEncoder.withSecretKey(key).algorithm(MacAlgorithm.HS256).build()
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }

    private static String encode(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
}
