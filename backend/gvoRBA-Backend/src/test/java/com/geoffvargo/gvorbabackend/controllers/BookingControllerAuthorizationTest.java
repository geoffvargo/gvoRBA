package com.geoffvargo.gvorbabackend.controllers;

import com.geoffvargo.gvorbabackend.calendar.*;
import com.geoffvargo.gvorbabackend.exceptions.*;
import com.geoffvargo.gvorbabackend.models.*;
import com.geoffvargo.gvorbabackend.repos.*;
import com.geoffvargo.gvorbabackend.security.jwt.*;
import com.geoffvargo.gvorbabackend.services.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.*;
import org.mockito.*;
import org.mockito.junit.jupiter.*;
import org.springframework.context.*;
import org.springframework.http.*;
import org.springframework.security.core.authority.*;

import java.time.*;
import java.util.*;

import lombok.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class BookingControllerAuthorizationTest {
	@Mock
	private BookingService bookingService;
	@Mock
	private BookingRepository bookingRepository;
	@Mock
	private UserRepository userRepository;
	@Mock
	private RoomRepository roomRepository;
	@Mock
	private ApplicationEventPublisher applicationEventPublisher;
	@Mock
	private BookingIcsService bookingIcsService;
	
	@InjectMocks
	private BookingController controller;
	
	private User owner;
	private Booking booking;
	private UserDetailsImpl stranger;
	private UserDetailsImpl admin;
	
	@BeforeEach
	/// MARK: setUp()
	void setUp() {
		owner = User.builder()
			        .id(7L)
			        .email("owner@test.com")
			        .name("owner")
			        .build()
			        .withDefaultPrefs();
		
		booking = Booking.builder()
			          .id(42L)
			          .room(new Room())
			          .user(owner)
			          .attendees(new HashSet<>())
			          .build();
		
		stranger = new UserDetailsImpl();
		
		admin = UserDetailsImpl.builder()
			        .id(1L)
			        .email("admin@test.com")
			        .username("admin")
			        .password(null)
			        .authorities(List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
			        .build();
		
		when(bookingRepository.findById(booking.getId())).thenReturn(Optional.of(booking));
	}
	
	@Test
	/// MARK: StrangerCannotEditBooking()
	void StrangerCannotEditBooking() {
		ResponseEntity<?> result = controller.editBooking(booking.getId(), BookingRequest.fromBooking(booking),
			stranger);
		
		assertThat(result.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
		
		verify(bookingService, never()).saveOrConflict(any(Booking.class));
	}
	
	@Test
	/// MARK: adminCanEditSomeoneElsesBooking()
	void adminCanEditSomeoneElsesBooking() {
		when(roomRepository.findById(booking.getRoom().getId())).thenReturn(Optional.of(booking.getRoom()));
		
		val result = controller.editBooking(booking.getId(), BookingRequest.fromBooking(booking), admin);
		
		assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
	}
	
	@Test
	/// MARK: attendeeCanReadBooking()
	void attendeeCanReadBooking() {
		User user = User.builder()
			            .id(stranger.getId())
			            .build();
		
		booking.getAttendees().add(user);
		
		val result = controller.getBookingById(booking.getId(), stranger);
		
		assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
	}
	
	@Test
	/// MARK: uncancelIntoTakenSlotThrowsConflict()
	void uncancelIntoTakenSlotThrowsConflict() {
		booking.setStatus(BookingStatus.CANCELLED);
		booking.setCancelledAt(LocalDateTime.now());
		
		when(bookingService.saveOrConflict(booking)).thenThrow(
			new OverlapConflictException(
				ErrorCode.BOOKING_CONFLICT,
				HttpStatus.CONFLICT,
				"test"
			));
		
		val userDetails = UserDetailsImpl.builder()
			                  .id(owner.getId())
			                  .username(owner.getName())
			                  .build();
		
		assertThatThrownBy(() -> controller.uncancelBooking(booking.getId(), userDetails)).isInstanceOf(
			OverlapConflictException.class);
	}
	
	@Test
	// MARK: strangerCannotReadBooking()
	void strangerCannotReadBooking() {
		val result = controller.getBookingById(booking.getId(), stranger);
		
		assertThat(result.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
	}
}
