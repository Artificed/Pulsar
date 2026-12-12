import config from "@/lib/api/config";
import ApiClient from "@/lib/api/client";
import { ApiResponse } from "@/lib/api/response";
import { getAccessToken } from "@/features/auth/session";
import { GetBookingByIdResponse } from "../types/dtos/get-booking-by-id";
import { CreateBookingRequest, CreateBookingResponse } from "../types/dtos/create-booking";
import { DeleteBookingRequest, DeleteBookingResponse } from "../types/dtos/delete-booking";
import { GetMyBookingsResponse } from "../types/dtos/get-my-bookings";
import { otelLog } from "@/lib/otel/instrumentation";

const bookingClient = new ApiClient(config.BOOKING_SERVICE_URL, getAccessToken);

const getBookingById = async (id: string): Promise<ApiResponse<GetBookingByIdResponse>> => {
  otelLog.debug("Fetching booking by id: {}", { bookingId: id });
  const result = await bookingClient.get<GetBookingByIdResponse>(`/bookings/${id}`);
  if (result.error) {
    otelLog.warn("Booking not found with id: {}", { bookingId: id });
  } else {
    otelLog.debug("Successfully retrieved booking with id: {}", { bookingId: id });
  }
  return result;
}

const getMyBookings = async (): Promise<ApiResponse<GetMyBookingsResponse>> => {
  otelLog.info("Fetching my bookings");
  const result = await bookingClient.get<GetMyBookingsResponse>("/bookings");
  if (result.error) {
    otelLog.error("Failed to fetch my bookings: {}", { error: result.error });
  } else {
    otelLog.info("Successfully retrieved {} bookings", { count: result.payload?.length || 0 });
  }
  return result;
}

const createBooking = async (payload: CreateBookingRequest): Promise<ApiResponse<CreateBookingResponse>> => {
  otelLog.info("Executing CreateBookingCommand for eventId: {}", { eventId: payload.eventId });
  const result = await bookingClient.post<CreateBookingResponse, CreateBookingRequest>("/bookings", payload);
  if (result.error) {
    otelLog.warn("Failed to create booking - {}", { eventId: payload.eventId, error: result.error });
  } else {
    otelLog.info("Successfully created booking");
  }
  return result;
}

const deleteBooking = async (payload: DeleteBookingRequest): Promise<ApiResponse<DeleteBookingResponse>> => {
  otelLog.info("Executing DeleteBookingCommand for bookingId: {}", { bookingId: payload.id });
  const result = await bookingClient.delete<DeleteBookingResponse>(`/bookings/${payload.id}`);
  if (result.error) {
    otelLog.warn("Failed to delete booking - booking not found with id: {}", { bookingId: payload.id });
  } else {
    otelLog.info("Successfully deleted booking with id: {}", { bookingId: payload.id });
  }
  return result;
}

export const bookingService = {
  getMyBookings,
  getBookingById,
  createBooking,
  deleteBooking,
};
