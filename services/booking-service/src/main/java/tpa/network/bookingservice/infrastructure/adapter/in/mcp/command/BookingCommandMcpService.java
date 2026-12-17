package tpa.network.bookingservice.infrastructure.adapter.in.mcp.command;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.stereotype.Service;
import tpa.network.bookingservice.domain.port.in.command.CreateBookingCommand;
import tpa.network.bookingservice.domain.port.in.command.DeleteBookingCommand;
import tpa.network.bookingservice.infrastructure.adapter.in.mcp.CurrentUser;

@Slf4j
@Service
@RequiredArgsConstructor
public class BookingCommandMcpService {

    private final CreateBookingCommand createBookingCommand;
    private final DeleteBookingCommand deleteBookingCommand;
    private final CurrentUser currentUser;

    @McpTool(description = "Book seats at an event for the logged-in user")
    public String createBooking(String eventId, int quantity) {
        var userId = currentUser.id();
        log.info("MCP - Received createBooking request for userId: {}, eventId: {}", userId, eventId);
        var request = new CreateBookingCommand.CreateBookingRequest(userId, eventId, quantity);
        var bookingId = createBookingCommand.execute(request);
        log.info("MCP - Successfully created booking with id: {}", bookingId.getValue());
        return bookingId.getValue();
    }

    @McpTool(description = "Cancel one of the logged-in user's bookings by its ID")
    public String deleteBooking(String bookingId) {
        log.info("MCP - Received deleteBooking request for id: {}", bookingId);
        var request = new DeleteBookingCommand.DeleteBookingRequest(bookingId, currentUser.id());
        var deletedId = deleteBookingCommand.execute(request);
        log.info("MCP - Successfully deleted booking with id: {}", deletedId.getValue());
        return deletedId.getValue();
    }
}
