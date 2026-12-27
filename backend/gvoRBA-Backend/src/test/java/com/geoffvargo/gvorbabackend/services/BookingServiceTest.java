package com.geoffvargo.gvorbabackend.services;

import com.geoffvargo.gvorbabackend.exceptions.*;
import com.geoffvargo.gvorbabackend.models.*;
import com.geoffvargo.gvorbabackend.repos.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.*;
import org.mockito.*;
import org.mockito.junit.jupiter.*;
import org.springframework.context.*;

import java.time.*;

import lombok.*;

import static org.assertj.core.api.AssertionsForClassTypes.*;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {
	@Mock
	private BookingService bookingService;
	@Mock
	private BookingRepository bookingRepository;
	@Mock
	private ApplicationEventPublisher appEventPublisher;
	
	@BeforeEach
	void setup() {
		val frozenAt = Clock.fixed(
			LocalDateTime.of(2027, 1, 4, 9, 0)
				.atZone(BookingService.BOOKING_ZONE)
				.toInstant(),
			ZoneOffset.UTC
		);
		
		bookingService = new BookingService(bookingRepository, appEventPublisher, frozenAt);
	}
	
	@Test
	void rejectsInactiveRoom() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(false)
			            .build();
		
		assertThatThrownBy(() ->
			                   bookingService.validateSlot(room,
				                   LocalDateTime.of(2027, 1, 5, 10, 0),
				                   LocalDateTime.of(2027, 1, 5, 11, 0)))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.ROOM_INACTIVE);
	}
	
	@Test
	void rejectsRoomWithNullActiveFlag() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(null)
			            .build();
		
		assertThatThrownBy(() ->
			                   bookingService.validateSlot(room,
				                   LocalDateTime.of(2027, 1, 5, 10, 0),
				                   LocalDateTime.of(2027, 1, 5, 11, 0)))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.ROOM_INACTIVE);
	}
	
	@Test
	void rejectsMissingEnd() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(true)
			            .build();
		
		assertThatThrownBy(() ->
			                   bookingService.validateSlot(room,
				                   LocalDateTime.of(2027, 1, 5, 10, 0),
				                   null))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.VALIDATION_FAILED);
	}
	
	@Test
	void rejectsEndEqualToStart() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(true)
			            .build();
		
		assertThatThrownBy(() ->
			                   bookingService.validateSlot(room,
				                   LocalDateTime.of(2027, 1, 5, 10, 0),
				                   LocalDateTime.of(2027, 1, 5, 10, 0)))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.VALIDATION_FAILED);
	}
	
	@Test
	void rejectsOffGridTime() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(true)
			            .build();
		
		assertThatThrownBy(() ->
			                   bookingService.validateSlot(room,
				                   LocalDateTime.of(2027, 1, 5, 10, 10),
				                   LocalDateTime.of(2027, 1, 5, 11, 10)))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.VALIDATION_FAILED);
	}
	
	@Test
	void rejectsOverMaxDuration() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(true)
			            .build();
		
		assertThatThrownBy(() ->
			                   bookingService.validateSlot(room,
				                   LocalDateTime.of(2027, 1, 5, 10, 0),
				                   LocalDateTime.of(2027, 1, 5, 14, 15)))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.VALIDATION_FAILED);
	}
	
	@Test
	void rejectsPastStart() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(true)
			            .build();
		
		assertThatThrownBy(() ->
			                   bookingService.validateSlot(room,
				                   LocalDateTime.of(2027, 1, 4, 8, 45),
				                   LocalDateTime.of(2027, 1, 4, 9, 45)))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.VALIDATION_FAILED);
	}
	
	@Test
	void rejectsStartAtNow() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(true)
			            .build();
		
		assertThatThrownBy(() ->
			                   bookingService.validateSlot(room,
				                   LocalDateTime.of(2027, 1, 4, 9, 0),
				                   LocalDateTime.of(2027, 1, 4, 10, 0)))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.VALIDATION_FAILED);
	}
	
	@Test
	void rejectsStartPastHorizon() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(true)
			            .build();
		
		assertThatThrownBy(() ->
			                   bookingService.validateSlot(room,
				                   LocalDateTime.of(2027, 2, 4, 10, 0),
				                   LocalDateTime.of(2027, 2, 4, 11, 0)))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.VALIDATION_FAILED);
	}
	
	@Test
	void acceptsLastDayOfHorizon() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(true)
			            .build();
		
		assertThatCode(() ->
			               bookingService.validateSlot(room,
				               LocalDateTime.of(2027, 2, 2, 16, 0),
				               LocalDateTime.of(2027, 2, 2, 17, 0)))
			.doesNotThrowAnyException();
	}
	
	@Test
	void rejectsStartBeforeOpening() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(true)
			            .build();
		
		assertThatThrownBy(() ->
			                   bookingService.validateSlot(room,
				                   LocalDateTime.of(2027, 1, 5, 7, 0),
				                   LocalDateTime.of(2027, 1, 5, 8, 0)))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.OUT_OF_HOURS);
	}
	
	@Test
	void rejectsEndAfterClosing() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(true)
			            .build();
		
		assertThatThrownBy(() ->
			                   bookingService.validateSlot(room,
				                   LocalDateTime.of(2027, 1, 5, 17, 30),
				                   LocalDateTime.of(2027, 1, 5, 18, 15)))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.OUT_OF_HOURS);
	}
	
	@Test
	void acceptsValidSlot() {
		Room room = Room.builder()
			            .name("test room")
			            .capacity(10)
			            .isActive(true)
			            .build();
		
		assertThatCode(() ->
			               bookingService.validateSlot(room,
				               LocalDateTime.of(2027, 1, 5, 10, 0),
				               LocalDateTime.of(2027, 1, 5, 11, 0)))
			.doesNotThrowAnyException();
	}
	
	@Test
	void requireFutureRejectsStartedBooking() {
		Booking booking = Booking.builder()
			                  .startsAt(LocalDateTime.of(2027, 1, 4, 7, 0))
			                  .build();
		
		assertThatThrownBy(() ->
			                   bookingService.requireFuture(booking))
			.isInstanceOf(BookingRuleException.class)
			.extracting("code")
			.isEqualTo(ErrorCode.VALIDATION_FAILED);
	}
	
	@Test
	void requireFutureAcceptsLaterBooking() {
		Booking booking = Booking.builder()
			                  .startsAt(LocalDateTime.of(2027, 1, 5, 10, 0))
			                  .build();
		
		assertThatCode(() ->
			              bookingService.requireFuture(booking))
			.doesNotThrowAnyException();
	}
}
