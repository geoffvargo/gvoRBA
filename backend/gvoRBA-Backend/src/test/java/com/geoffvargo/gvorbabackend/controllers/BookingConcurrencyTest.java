package com.geoffvargo.gvorbabackend.controllers;

import com.geoffvargo.gvorbabackend.exceptions.*;
import com.geoffvargo.gvorbabackend.models.*;
import com.geoffvargo.gvorbabackend.repos.*;
import com.geoffvargo.gvorbabackend.security.jwt.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.test.context.*;
import org.springframework.boot.testcontainers.service.connection.*;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;

import lombok.*;

import static org.assertj.core.api.Assertions.*;

@Testcontainers
@SpringBootTest(properties = {"app.mfa.ecryption-password=concurrency-test-only",
                              "app.mfa.ecryption-salt=0123456789abcdef"})
class BookingConcurrencyTest {
	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16");
	
	static final int CALLERS = 8;
	
	enum Outcome {BOOKED, CONFLICT}
	
	@Autowired
	BookingController bookingController;
	@Autowired
	UserRepository userRepository;
	@Autowired
	RoomRepository roomRepository;
	@Autowired
	RoleRepository roleRepository;
	@Autowired
	BookingRepository bookingRepository;
	
	User member;
	Room room;
	
	@BeforeEach
	/// MARK: createMemberAndRoom()
	void createMemberAndRoom() {
		String suffix = String.valueOf(System.nanoTime());
		
		Role role = roleRepository.findByRoleName(AppRole.ROLE_USER).orElseThrow();
		
		User user = User.builder()
			            .name("test person" + suffix)
			            .email("test@person.local")
			            .role(role)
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
	}
	
	/// MARK: nextBusinesssDayAt()
	private static LocalDateTime nextBusinesssDayAt(LocalTime time) {
		LocalDate nextBusinessDay = LocalDate.now();
		
		do {
			nextBusinessDay = nextBusinessDay.plusDays(1);
		} while (nextBusinessDay.getDayOfWeek().getValue() > 5);
		
		return nextBusinessDay.atTime(time);
	}
	
	/// MARK: attemtpBooking()
	/// One booking attempt. Runs on a pool thread.
	private Outcome attemptBooking(BookingRequest request, UserDetailsImpl caller, CyclicBarrier startLine)
	throws InterruptedException, BrokenBarrierException {
		startLine.await();
		
		try {
			bookingController.addBooking(request, caller);
			return Outcome.BOOKED;
		} catch (OverlapConflictException e) {
			return Outcome.CONFLICT;
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}
	
	@Test
	/// MARK: test
	void onlyOneOfSimultaneousBookingsForSameSlotSucceeds() throws Exception {
		LocalDateTime timeslot = nextBusinesssDayAt(LocalTime.of(10, 0));
		val end = timeslot.plusHours(1);
		
		BookingRequest bookingRequest = BookingRequest.builder()
			                                .roomId(room.getId())
			                                .userId(member.getId())
			                                .startsAt(timeslot)
			                                .endsAt(end)
			                                .status(BookingStatus.CONFIRMED)
			                                .build();
		
		UserDetailsImpl userDetails = UserDetailsImpl.build(member);
		
		CyclicBarrier barry = new CyclicBarrier(CALLERS);
		Callable<Outcome> tasks = () -> attemptBooking(bookingRequest, userDetails, barry);
		
		try (ExecutorService threads = Executors.newFixedThreadPool(CALLERS)) {
//			val results = threads.invokeAll(Collections.nCopies(CALLERS, tasks), 20, TimeUnit.SECONDS)
//				              .stream().map(Future::resultNow).toList();
			List<Outcome> results = new ArrayList<>();
			
			for (Future<Outcome> f : threads.invokeAll(Collections.nCopies(CALLERS, tasks), 20, TimeUnit.SECONDS)) {
				results.add(f.get());
			}
			
			assertThat(results).containsOnlyOnce(Outcome.BOOKED);
			assertThat(bookingRepository.findForRoomInRange(room.getId(), timeslot, end))
				.hasSize(1);
		}
	}
}
