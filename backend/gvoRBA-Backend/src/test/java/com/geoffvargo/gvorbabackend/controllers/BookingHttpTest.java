package com.geoffvargo.gvorbabackend.controllers;

import com.geoffvargo.gvorbabackend.models.*;
import com.geoffvargo.gvorbabackend.repos.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.resttestclient.autoconfigure.*;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.*;
import org.springframework.boot.testcontainers.service.connection.*;
import org.springframework.http.*;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.*;
import org.springframework.test.web.servlet.client.*;
import org.springframework.test.web.servlet.client.assertj.*;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.postgresql.*;

import java.time.*;
import java.util.*;

import lombok.extern.slf4j.*;
import lombok.*;
import tools.jackson.databind.json.*;

import static org.assertj.core.api.AssertionsForClassTypes.*;

@Slf4j
@Testcontainers
@AutoConfigureRestTestClient
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
                properties = {"app.mfa.ecryption-password=concurrency-test-only",
                              "app.mfa.ecryption-salt=0123456789abcdef"})
class BookingHttpTest {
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
	PasswordEncoder passwordEncoder;
	
	@LocalServerPort
	int port;
	
	RestTestClient client;
	User member;
	Room room;
	
	static final String PASSWORD = UUID.randomUUID().toString();
	
	// MARK: createMemberAndRoom()
	@BeforeEach
	void createMemberAndRoom() {
		String suffix = String.valueOf(System.nanoTime());
		
		Role role = roleRepository.findByRoleName(AppRole.ROLE_USER).orElseThrow();
		
		member = userRepository.save(User.builder()
			                             .name("test person" + suffix)
			                             .email("test@person.local")
			                             .role(role)
			                             .password(passwordEncoder.encode(PASSWORD))
			                             .createdOn(Date.from(Instant.now()))
			                             .enabled(true)
			                             .build()
			                             .withDefaultPrefs());
		
		room = roomRepository.save(Room.builder()
			                           .name("Test Room")
			                           .location("Test Location")
			                           .capacity(2)
			                           .isActive(true)
			                           .createdOn(LocalDateTime.now())
			                           .build());
		
		client = RestTestClient.bindToServer()
			         .baseUrl("http://localhost:" + port)
			         .build();
	}
	
	private static LocalDateTime nextBusinesssDayAt(LocalTime time) {
		LocalDate nextBusinessDay = LocalDate.now();
		
		do {
			nextBusinessDay = nextBusinessDay.plusDays(1);
		} while (nextBusinessDay.getDayOfWeek().getValue() > 4);
		
		return nextBusinessDay.atTime(time);
	}
	
	// MARK: outOfHoursBookingReturns400Json()
	@Test
	void outOfHoursBookingReturns400Json() {
		String token = signIn();
		
		val bookingRequestBody = Map.of(
			"roomId", room.getId(),
			"userId", member.getId(),
			"startsAt", nextBusinesssDayAt(LocalTime.of(7, 0)).toString(),
			"endsAt", nextBusinesssDayAt(LocalTime.of(8, 0)).toString(),
			"status", "CONFIRMED"
		);
		
		val bookingResponse = client.post().uri("/api/bookings/add-booking")
			                      .contentType(MediaType.APPLICATION_JSON)
			                      .header("Authorization", "Bearer " + token)
			                      .body(bookingRequestBody)
			                      .exchange()
			                      .expectStatus().isBadRequest();
		
		log.info("\n\n\n{}\n\n\n", bookingResponse);
	}
	
	@SuppressWarnings("DataFlowIssue")
	private String signIn() {
		val credentials = Map.of("username", member.getName(), "password", PASSWORD);
		
		val loginResponse = client.post().uri("/api/auth/public/signin")
			                    .contentType(MediaType.APPLICATION_JSON)
			                    .body(credentials)
			                    .exchange()
			                    .expectStatus().isEqualTo(HttpStatus.OK);
		
		String token = (String) loginResponse.returnResult(Map.class)
			                        .getResponseBody()
			                        .get("jwtToken");
		
		log.info("\n\n\n{}\n\n\n", token);
		
		return token;
	}
	
	// MARK: overlappingBookingReturns409Json()
	@Test
	void overlappingBookingReturns409Json() {
		String token = signIn();
		
		val firstBooking = Map.of(
			"roomId", room.getId(),
			"userId", member.getId(),
			"startsAt", nextBusinesssDayAt(LocalTime.of(10, 0)).toString(),
			"endsAt", nextBusinesssDayAt(LocalTime.of(11, 0)).toString(),
			"status", "CONFIRMED");
		
		val firstResponse = client.post().uri("/api/bookings/add-booking")
			                    .contentType(MediaType.APPLICATION_JSON)
			                    .header("Authorization", "Bearer " + token)
			                    .body(firstBooking)
			                    .exchange();
		
		assertThat(RestTestClientResponse.from(firstResponse).assertThat().hasStatus2xxSuccessful());
		log.info("\n\n\n{}\n\n\n", JsonMapper.shared()
			                           .readTree(firstResponse.returnResult().getResponseBodyContent())
			                           .toPrettyString());
		
		val secondBooking = Map.of(
			"roomId", room.getId(),
			"userId", member.getId(),
			"startsAt", nextBusinesssDayAt(LocalTime.of(10, 0)).toString(),
			"endsAt", nextBusinesssDayAt(LocalTime.of(11, 0)).toString(),
			"status", "CONFIRMED");
		
		val secondResponse = client.post().uri("/api/bookings/add-booking")
			                     .contentType(MediaType.APPLICATION_JSON)
			                     .header("Authorization", "Bearer " + token)
			                     .body(secondBooking)
			                     .exchange();
		
		RestTestClientResponse.from(secondResponse).assertThat().hasStatus4xxClientError().hasStatus(409);
		log.info("\n\n\n{}\n\n\n", JsonMapper.shared()
			                           .readTree(secondResponse.returnResult().getResponseBodyContent())
			                           .toPrettyString());
	}
	
	// MARK: bookingWithoutTokenReturns401()
	@Test
	void bookingWithoutTokenReturns401() {
		val booking = Map.of(
			"roomId", room.getId(),
			"userId", member.getId(),
			"startsAt", nextBusinesssDayAt(LocalTime.of(10, 0)).toString(),
			"endsAt", nextBusinesssDayAt(LocalTime.of(11, 0)).toString(),
			"status", "CONFIRMED");
		
		val bookingResponse = client.post().uri("/api/bookings/add-booking")
			                      .contentType(MediaType.APPLICATION_JSON)
			                      .body(booking)
			                      .exchange();
		
		RestTestClientResponse.from(bookingResponse).assertThat().hasStatus(HttpStatus.UNAUTHORIZED);
		log.info("\n\n\n{}\n\n\n", JsonMapper.shared()
			                           .readTree(bookingResponse.returnResult().getResponseBodyContent())
			                           .toPrettyString());
	}
	
	// MARK: roomListWithoutFiltersReturnsRooms()
	@Test
	void roomListWithoutFiltersReturnsRooms() {
		String token = signIn();
		
		Room[] response = client.get().uri("/api/rooms")
			                  .header("Authorization", "Bearer " + token)
			                  .exchange()
			                  .expectStatus()
			                  .isEqualTo(HttpStatus.OK)
			                  .returnResult(Room[].class)
			                  .getResponseBody();
		
		log.info("\n\n\n{}\n\n\n", response.toString());
		
		assertThat(response).extracting(Room::getId).contains(room.getId());
	}
}
