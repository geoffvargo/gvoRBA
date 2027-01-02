package com.geoffvargo.gvorbabackend.controllers;

import com.geoffvargo.gvorbabackend.calendar.*;
import com.geoffvargo.gvorbabackend.exceptions.*;
import com.geoffvargo.gvorbabackend.models.*;
import com.geoffvargo.gvorbabackend.models.User;
import com.geoffvargo.gvorbabackend.notification.*;
import com.geoffvargo.gvorbabackend.repos.*;
import com.geoffvargo.gvorbabackend.security.jwt.*;
import com.geoffvargo.gvorbabackend.services.*;

import org.springframework.context.*;
import org.springframework.http.*;
import org.springframework.security.core.*;
import org.springframework.security.core.annotation.*;
import org.springframework.security.core.userdetails.*;
import org.springframework.web.bind.annotation.*;

import java.lang.reflect.*;
import java.nio.charset.*;
import java.util.*;
import java.util.logging.*;

import lombok.*;
import lombok.extern.slf4j.*;

@Slf4j @RestController
@RequiredArgsConstructor
@RequestMapping("/api/bookings")
public class BookingController {
	public static final Logger LOGGER = Logger.getLogger(BookingController.class.getName());
	
	private final BookingRepository bookingRepository;
	
	private final UserRepository userRepository;
	
	private final RoomRepository roomRepository;
	
	private final ApplicationEventPublisher appEventPublisher;
	
	private final BookingIcsService bookingIcsService;
	
	private final BookingService bookingService;
	
	/**
	 * RFC 5545 8.1: the registered media type is text/calendar.
	 */
	public static final MediaType TEXT_CALENDAR = new MediaType("text", "calendar", StandardCharsets.UTF_8);
	
	private void publishCalendarEvent(Booking booking, Boolean cancelled) {
		String desciption = Objects.toString(booking.getPurpose(), "") +
		                    "\nBooked by: " + booking.getUser().getName();
		
		LOGGER.info(desciption);
		
		appEventPublisher.publishEvent(
			new BookingCalendarEvent(
				booking.getId(),
				booking.getRoom().getName(),
				desciption,
				booking.getStartsAt(),
				booking.getEndsAt(),
				cancelled,
				booking.getRoom().getId()
			)
		);
	}
	
	// MARK: downloadIcs()
	@GetMapping("/{id}/calendar.ics")
	public ResponseEntity<byte[]> downloadIcs(@PathVariable Long id,
	                                          @AuthenticationPrincipal UserDetails userDetails) {
		String username = userDetails.getUsername();
		
		byte[] ans = bookingIcsService.exportIcs(id, username, isAdmin(userDetails)).getBytes();
		
		ContentDisposition disposition = ContentDisposition.attachment()
			                                 .filename("bookings-" + id + ".ics")
			                                 .build();
		
		return ResponseEntity.ok()
			       .contentType(TEXT_CALENDAR)
			       .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
			       .body(ans);
	}
	
	// MARK: getAllBookings()
	@GetMapping()
	public ResponseEntity<List<Booking>> getAllBookings() {
		return ResponseEntity.ok(bookingRepository.findAll());
	}
	
	// MARK: getBookingById()
	@GetMapping("/{id}")
	public ResponseEntity<Booking> getBookingById(@PathVariable Long id,
	                                              @AuthenticationPrincipal UserDetailsImpl userDetails) {
		Booking booking = bookingRepository.findById(id).orElseThrow(
			() -> new BookingNotFoundException(id)
		);
		
		if (!booking.getUser().getId().equals(userDetails.getId())
		    && booking.getAttendees().stream().noneMatch(attendee -> attendee.getId().equals(userDetails.getId()))
		    && !isAdmin(userDetails)) {
			return ResponseEntity.notFound()
				.build();
		}
		
		return ResponseEntity.ok(booking);
	}
	
	// MARK: addBooking()
	@PostMapping("/add-booking")
	public ResponseEntity<Booking> addBooking(@RequestBody BookingRequest request,
	                                          @AuthenticationPrincipal UserDetailsImpl userDetails) {
		User user = userRepository.findById(
			isAdmin(userDetails) ? request.getUserId() : userDetails.getId()
		).orElseThrow();
		
		Room room = roomRepository.findById(request.getRoomId()).orElseThrow();
		
		bookingService.validateSlot(room, request.getStartsAt(), request.getEndsAt());
		
		Set<User> attendees = request.getAttendees() == null
		                      ? new HashSet<>()
		                      : new HashSet<>(userRepository.findAllById(request.getAttendees()));
		
		Booking booking = Booking.builder()
			                  .room(room)
			                  .user(user)
			                  .startsAt(request.getStartsAt())
			                  .endsAt(request.getEndsAt())
			                  .purpose(request.getPurpose())
			                  .status(request.getStatus())
			                  .attendees(attendees)
			                  .build();
		
		Booking saved = bookingService.saveOrConflict(booking);
		publishCalendarEvent(booking, false);
		
		if (user.getUserPrefs().getConfirmBookings() && user.getUserPrefs().getEmailNotification()) {
			appEventPublisher.publishEvent(
				new BookingConfirmedEvent(
					saved.getId(),
					user.getEmail(),
					user.getName(),
					saved.getRoom().getName(),
					saved.getStartsAt(),
					saved.getEndsAt()
				)
			);
		}
		
		return ResponseEntity.ok(booking);
	}
	
	// MARK: addBookings()
	@PostMapping("/add-bookings")
	public ResponseEntity<List<Booking>> addBookings(@RequestBody List<BookingRequest> requests) {
		User user;
		Room room;
		Booking booking;
		
		List<Booking> bookings = new ArrayList<>();
		
		for (BookingRequest request : requests) {
			user = userRepository.findById(request.getUserId()).orElseThrow();
			room = roomRepository.findById(request.getRoomId()).orElseThrow();
			
			booking = Booking.builder()
				          .room(room)
				          .user(user)
				          .startsAt(request.getStartsAt())
				          .endsAt(request.getEndsAt())
				          .purpose(request.getPurpose())
				          .status(request.getStatus())
				          .build();
			
			try {
				bookingService.validateSlot(booking.getRoom(), booking.getStartsAt(), booking.getEndsAt());
				bookingService.saveOrConflict(booking);
				publishCalendarEvent(booking, false);
			} catch (OverlapConflictException | BookingRuleException e) {
				LOGGER.log(Level.WARNING, "Data Integrity Violation", e);
				continue;
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
			
			bookings.add(booking);
		}
		
		if (!bookings.isEmpty()) {
			return ResponseEntity.ok(bookings);
		} else {
			return ResponseEntity.notFound()
				       .build();
		}
	}
	
	// MARK: editBooking
	@PatchMapping("{id}/edit")
	public ResponseEntity<?> editBooking(@PathVariable Long id, @RequestBody BookingRequest request,
	                                     @AuthenticationPrincipal UserDetailsImpl userDetails) {
		Booking booking = bookingRepository.findById(id).orElseThrow(
			() -> new BookingNotFoundException(id)
		);
		
		if (!booking.getUser().getId().equals(userDetails.getId()) && !isAdmin(userDetails)) {
			return ResponseEntity.notFound()
				       .build();
		}
		
		User user = booking.getUser();
		
		Room room = roomRepository.findById(request.getRoomId()).orElseThrow(
			() -> new RoomNotFoundException(request.getRoomId())
		);
		
		List<String> changes = new ArrayList<>();
		for (Field f : BookingRequest.class.getDeclaredFields()) {
			f.setAccessible(true);
			try {
				if (!Objects.deepEquals(f.get(BookingRequest.fromBooking(booking)), f.get(request))) {
					changes.add(f.getName());
				}
			} catch (IllegalAccessException e) {
				throw new RuntimeException(e);
			}
		}
		
		if (changes.contains("startsAt") || changes.contains("endsAt")) {
			bookingService.validateSlot(booking.getRoom(), booking.getStartsAt(), booking.getEndsAt());
		}
		
		Set<User> attendees = request.getAttendees() == null
		                      ? new HashSet<>()
		                      : new HashSet<>(userRepository.findAllById(request.getAttendees()));
		
		booking.setStartsAt(request.getStartsAt());
		booking.setEndsAt(request.getEndsAt());
		booking.setPurpose(request.getPurpose());
		booking.setAttendees(attendees);
		
		Booking saved = bookingService.saveOrConflict(booking);
		
		if (user.getUserPrefs().getEmailNotification() || user.getUserPrefs().getNotifyOnBookingChange()) {
			LOGGER.info("Booking " + booking.getId() + " updated");
			appEventPublisher.publishEvent(
				new BookingChangedEvent(
					saved.getId(),
					user.getEmail(),
					user.getName(),
					saved.getRoom().getName(),
					saved.getStartsAt(),
					saved.getEndsAt(),
					changes
				)
			);
		}
		
		return ResponseEntity.ok(booking);
	}
	
	// MARK: getMyBookings()
	@GetMapping("/me")
	public ResponseEntity<?> getMyBookings(@AuthenticationPrincipal UserDetailsImpl userDetails) {
		Long id = userRepository.findByName(userDetails.getUsername()).orElseThrow().getId();
		
		List<Booking> bookings = bookingRepository.findByUser_IdOrderByStartsAtDesc(id);
		
		return ResponseEntity.ok(bookings);
	}
	
	// MARK: deleteBooking
	@DeleteMapping("/delete/{id}")
	public ResponseEntity<?> deleteBooking(@PathVariable Long id,
	                                       @AuthenticationPrincipal UserDetails userDetails) {
		Booking booking = bookingRepository.findById(id).orElseThrow(
			() -> new BookingNotFoundException(id)
		);
		
		if (booking.getUser().getName().equals(userDetails.getUsername()) ||
		    isAdmin(userDetails)) {
			bookingRepository.delete(booking);
			publishCalendarEvent(booking, true);
			return ResponseEntity.ok(booking);
		}
		
		return ResponseEntity.notFound()
			       .build();
	}
	
	// MARK: isAdmin()
	private boolean isAdmin(UserDetails userDetails) {
		return userDetails.getAuthorities().stream()
			       .map(GrantedAuthority::getAuthority)
			       .toList()
			       .contains("ROLE_ADMIN");
	}
	
	// MARK: cancelBooking()
	@PatchMapping("/cancel/{id}")
	public ResponseEntity<?> cancelBooking(@PathVariable Long id,
	                                       @AuthenticationPrincipal UserDetailsImpl userDetails) {
		Booking booking = bookingRepository.findById(id).orElseThrow(
			() -> new BookingNotFoundException(id)
		);
		
		User user = userRepository.findById(userDetails.getId()).orElseThrow(
			() -> new UserNotFoundException(userDetails.getId())
		);
		
		if (booking.getUser().getName().equals(userDetails.getUsername()) ||
		    isAdmin(userDetails)) {
			bookingService.requireFuture(booking);
			
			booking.setStatus(BookingStatus.CANCELLED);
			booking.setCancelledAt(bookingService.now());
			booking.setCancelledBy(user);
			Booking saved = bookingRepository.save(booking);
			publishCalendarEvent(booking, true);
			
			if (user.getUserPrefs().getEmailNotification() && user.getUserPrefs().getConfirmCancellations()) {
				if (isAdmin(userDetails)) {
					log.info("User is ADMIN.");
					appEventPublisher.publishEvent(
						new AdminBookingCancelEvent(
							saved.getId(),
							saved.getUser().getEmail(),
							saved.getUser().getName(),
							user.getName(),
							saved.getRoom().getName(),
							saved.getStartsAt(),
							saved.getEndsAt()
						)
					);
				} else {
					appEventPublisher.publishEvent(
						new BookingCancelledEvent(saved.getId(),
							user.getEmail(),
							user.getName(),
							saved.getRoom().getName(),
							saved.getStartsAt(),
							saved.getEndsAt())
					);
				}
			}
			
			return ResponseEntity.ok(booking);
		}
		
		throw new SecurityException("You do not have the appropriate rights to cancel this booking");
	}
	
	// MARK: uncancelBooking()
	@PatchMapping("/uncancel/{id}")
	public ResponseEntity<?> uncancelBooking(@PathVariable Long id,
	                                         @AuthenticationPrincipal UserDetailsImpl
		                                         userDetails) {
		Booking booking = bookingRepository.findById(id).orElseThrow(
			() -> new BookingNotFoundException(id)
		);
		
		if (booking.getUser().getName().equals(userDetails.getUsername()) ||
		    isAdmin(userDetails)) {
			booking.setStatus(BookingStatus.CONFIRMED);
			booking.setCancelledAt(null);
			booking.setCancelledBy(null);
			
			bookingService.saveOrConflict(booking);
			publishCalendarEvent(booking, false);
			
			if (booking.getUser().getUserPrefs().getConfirmBookings()) {
				appEventPublisher.publishEvent(
					new BookingConfirmedEvent(
						booking.getId(),
						booking.getUser().getEmail(),
						booking.getUser().getName(),
						booking.getRoom().getName(),
						booking.getStartsAt(),
						booking.getEndsAt()
					)
				);
			}
			
			return ResponseEntity.ok(booking);
		}
		
		throw new SecurityException("You do not have the appropriate rights to uncancel this booking");
	}
}
