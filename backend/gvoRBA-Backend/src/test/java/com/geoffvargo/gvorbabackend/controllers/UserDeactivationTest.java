package com.geoffvargo.gvorbabackend.controllers;

import com.geoffvargo.gvorbabackend.models.*;
import com.geoffvargo.gvorbabackend.repos.*;
import com.geoffvargo.gvorbabackend.security.jwt.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.*;
import org.springframework.boot.testcontainers.service.connection.*;
import org.springframework.security.core.authority.*;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.*;

import java.sql.Date;
import java.time.*;
import java.util.*;

import lombok.extern.slf4j.*;
import lombok.*;

import static org.assertj.core.api.Assertions.*;

@Slf4j @Testcontainers
@SpringBootTest(properties = {"app.mfa.ecryption-password=concurrency-test-only",
                              "app.mfa.ecryption-salt=0123456789abcdef"})
class UserDeactivationTest {
	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");
	
	@Autowired
	UserRepository userRepository;
	@Autowired
	RoomRepository roomRepository;
	@Autowired
	RoleRepository roleRepository;
	@Autowired
	BookingRepository bookingRepository;
	@Autowired
	AdminController adminController;
	
	User member;
	User admin;
	Room room;
	Booking morning;
	Booking afternoon;
	Booking lastWeek;
	
	@BeforeEach
	void createMemberAndRoom() {
		String suffix = String.valueOf(System.nanoTime());
		
		Role userRole = roleRepository.findByRoleName(AppRole.ROLE_USER).orElseThrow();
		Role adminRole = roleRepository.findByRoleName(AppRole.ROLE_ADMIN).orElseThrow();
		
		User user = User.builder()
			            .name("test person" + suffix)
			            .email("test@person.local")
			            .role(userRole)
			            .createdOn(Date.from(Instant.now()))
			            .enabled(true)
			            .build()
			            .withDefaultPrefs();
		
		member = userRepository.save(user);
		
		Room temp = Room.builder()
			            .name("Test Room")
			            .location("Test Location")
			            .capacity(2)
			            .isActive(true)
			            .createdOn(LocalDateTime.now())
			            .build();
		
		room = roomRepository.save(temp);
		
		admin = userRepository.save(User.builder()
			                            .name("admin")
			                            .email("admin@person.local")
			                            .role(adminRole)
			                            .createdOn(Date.from(Instant.now()))
			                            .enabled(true)
			                            .build()
			                            .withDefaultPrefs());
		
		morning = bookingRepository.save(Booking.builder()
			                                 .room(room)
			                                 .user(user)
			                                 .startsAt(nextBusinesssDayAt(LocalTime.of(10, 0)))
			                                 .endsAt(nextBusinesssDayAt(LocalTime.of(11, 0)))
			                                 .status(BookingStatus.CONFIRMED)
			                                 .build());
		
		afternoon = bookingRepository.save(Booking.builder()
			                                   .room(room)
			                                   .user(user)
			                                   .startsAt(nextBusinesssDayAt(LocalTime.of(13, 0)))
			                                   .endsAt(nextBusinesssDayAt(LocalTime.of(14, 0)))
			                                   .status(BookingStatus.CONFIRMED)
			                                   .build());
		
		lastWeek = bookingRepository.save(Booking.builder()
			                                  .room(room)
			                                  .user(user)
			                                  .startsAt(lastWeekAt(10, 0))
			                                  .endsAt(lastWeekAt(11, 0))
			                                  .status(BookingStatus.CONFIRMED)
			                                  .build());
	}
	
	private static LocalDateTime nextBusinesssDayAt(LocalTime time) {
		LocalDate nextBusinessDay = LocalDate.now();
		
		do {
			nextBusinessDay = nextBusinessDay.plusDays(1);
		} while (nextBusinessDay.getDayOfWeek().getValue() > 5);
		
		return nextBusinessDay.atTime(time);
	}
	
	private static LocalDateTime lastWeekAt(int hour, int minute) {
		return LocalTime.of(hour, minute).atDate(LocalDate.now().minusWeeks(1));
	}
	
	@Test
	void deactivationCancelsOnlyFutureBookings() {
		UserDetailsImpl userDetails = UserDetailsImpl.builder()
			                              .id(admin.getId())
			                              .username(admin.getName())
			                              .email(admin.getEmail())
			                              .authorities(List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))
			                              .build();
		
		adminController.toggleActive(userDetails, member.getId());
		
		morning = bookingRepository.findById(morning.getId()).orElseThrow();
		afternoon = bookingRepository.findById(afternoon.getId()).orElseThrow();
		lastWeek = bookingRepository.findById(lastWeek.getId()).orElseThrow();
		
		assertThat(morning)
			.returns(BookingStatus.CANCELLED, Booking::getStatus)
			.doesNotReturn(null, Booking::getCancelledAt)
			.extracting(e -> e.getCancelledBy().getId())
			.isEqualTo(admin.getId());
		
		assertThat(afternoon)
			.returns(BookingStatus.CANCELLED, Booking::getStatus)
			.doesNotReturn(null, Booking::getCancelledAt)
			.extracting(e -> e.getCancelledBy().getId())
			.isEqualTo(admin.getId());
		
		assertThat(lastWeek)
			.returns(BookingStatus.CONFIRMED, Booking::getStatus)
			.returns(null, Booking::getCancelledBy);
	}
	
	@Test
	void myBookingsAreNewestFirst() {
		val bookings = bookingRepository.findByUser_IdOrderByStartsAtDesc(member.getId());
		
		bookings.forEach(b -> log.info(String.valueOf(b.getStartsAt())));
		
		assertThat(bookings)
			.extracting(Booking::getStartsAt)
			.isSortedAccordingTo(Comparator.reverseOrder());
	}
}
