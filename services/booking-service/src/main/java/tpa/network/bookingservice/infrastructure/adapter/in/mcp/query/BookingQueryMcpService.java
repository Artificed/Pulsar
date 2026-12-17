package tpa.network.bookingservice.infrastructure.adapter.in.mcp.query;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.stereotype.Service;
import tpa.network.bookingservice.domain.exception.BookingNotFoundException;
import tpa.network.bookingservice.domain.port.in.query.GetBookingByIdQuery;
import tpa.network.bookingservice.domain.port.in.query.GetBookingsByUserIdQuery;
import tpa.network.bookingservice.domain.readmodel.BookingReadModel;
import tpa.network.bookingservice.domain.readmodel.BookingWithEventReadModel;
import tpa.network.bookingservice.infrastructure.adapter.in.mcp.CurrentUser;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingQueryMcpService {

    private final GetBookingsByUserIdQuery getBookingsByUserIdQuery;
    private final GetBookingByIdQuery getBookingByIdQuery;
    private final CurrentUser currentUser;

    @McpTool(description = "Retrieve the logged-in user's bookings with their event details")
    public List<BookingWithEventReadModel> getMyBookings() {
        log.info("MCP - Received getMyBookings request");
        var bookings = getBookingsByUserIdQuery.execute(currentUser.id());
        log.info("MCP - Found {} bookings", bookings.size());
        return bookings;
    }

    @McpTool(description = "Retrieve one of the logged-in user's bookings by its ID")
    public BookingReadModel getBookingById(String bookingId) {
        log.info("MCP - Received getBookingById request for id: {}", bookingId);
        return getBookingByIdQuery.execute(bookingId, currentUser.id())
                .map(booking -> {
                    log.info("MCP - Found booking with id: {}", bookingId);
                    return booking;
                })
                .orElseThrow(() -> {
                    log.warn("MCP - Booking not found with id: {}", bookingId);
                    return new BookingNotFoundException();
                });
    }
}
