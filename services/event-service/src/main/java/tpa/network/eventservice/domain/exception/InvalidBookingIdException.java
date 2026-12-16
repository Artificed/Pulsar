package tpa.network.eventservice.domain.exception;

public class InvalidBookingIdException extends RuntimeException {
    public InvalidBookingIdException() {
        super("Seats can only be changed for a valid booking ID");
    }
}
