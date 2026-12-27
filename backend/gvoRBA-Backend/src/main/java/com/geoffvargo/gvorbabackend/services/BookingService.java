package com.geoffvargo.gvorbabackend.services;

import com.geoffvargo.gvorbabackend.calendar.*;
import com.geoffvargo.gvorbabackend.exceptions.*;
import com.geoffvargo.gvorbabackend.models.*;
import com.geoffvargo.gvorbabackend.repos.*;

import org.springframework.context.*;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.stereotype.*;
import org.springframework.transaction.annotation.*;

import java.time.*;
import java.time.chrono.*;
import java.util.*;

import lombok.*;

@Service @RequiredArgsConstructor public class BookingService {
	public static final ZoneId BOOKING_ZONE = ZoneId.of("America/New_York");
	public static final LocalTime OPENS_AT = LocalTime.of(8, 0);
	public static final LocalTime CLOSES_AT = LocalTime.of(18, 0);
	public static final Duration MIN_DURATION = Duration.ofMinutes(15);
	public static final Duration MAX_DURATION = Duration.ofHours(4);
	public static final int HORIZON_DAYS = 30;
	
	private final BookingRepository bookingRepository;
	private final ApplicationEventPublisher appEventPublisher;
	private final Clock clock;
	
	/// MARK: now()
	public LocalDateTime now() {
		return LocalDateTime.now(clock.withZone(BOOKING_ZONE));
	}
	
	/// MARK: isntOnQuarterHour()
	private boolean isntOnQuarterHour(LocalDateTime time) {
		if (time.getSecond() != 0) {
			return true;
		}
		
		if (time.getNano() != 0) {
			return true;
		}
		
		return time.getMinute() % 15 != 0;
	}
	
	/// MARK: validDuration()
	private boolean validDuration(LocalDateTime start, LocalDateTime end) {
		val minutesPart = Duration.between(start, end);
		return minutesPart.compareTo(MIN_DURATION) >= 0 && minutesPart.compareTo(MAX_DURATION) <= 0;
	}
	
	/// MARK: validHours()
	private boolean validHours(LocalDateTime start, LocalDateTime end) {
		if (start.getDayOfWeek().getValue() > 5) {
			return false;
		}
		
		if (end.toLocalDate().isAfter(start.toLocalDate())) {
			return false;
		}
		
		if (start.toLocalTime().isBefore(OPENS_AT)) {
			return false;
		}
		
		return !end.toLocalTime().isAfter(CLOSES_AT);
	}
	
	/// MARK: validateSlot()
	public void validateSlot(Room room, LocalDateTime startsAt, LocalDateTime endsAt) {
		if (room == null || room.getIsActive() == null || !room.getIsActive()) {
			throw new BookingRuleException(
				"Room is inactive.",
				ErrorCode.ROOM_INACTIVE,
				HttpStatus.CONFLICT
			);
		}
		
		if (startsAt == null || endsAt == null || startsAt.isAfter(endsAt)) {
			throw new BookingRuleException(
				"Times are wrong.",
				ErrorCode.VALIDATION_FAILED,
				HttpStatus.BAD_REQUEST
			);
		}
		
		if (isntOnQuarterHour(startsAt) || isntOnQuarterHour(endsAt)) {
			throw new BookingRuleException(
				"Times aren't on the quarter hour.",
				ErrorCode.VALIDATION_FAILED,
				HttpStatus.BAD_REQUEST
			);
		}
		
		if (!validDuration(startsAt, endsAt)) {
			throw new BookingRuleException(
				"Duration is invalid.",
				ErrorCode.VALIDATION_FAILED,
				HttpStatus.BAD_REQUEST
			);
		}
		
		if (!startsAt.isAfter(now())) {
			throw new BookingRuleException(
				"Invalid start time.",
				ErrorCode.VALIDATION_FAILED,
				HttpStatus.BAD_REQUEST
			);
		}
		
		if (startsAt.toLocalDate().isAfter(now().toLocalDate().plusDays(HORIZON_DAYS))) {
			throw new BookingRuleException(
				"Start date is too far in the future.",
				ErrorCode.VALIDATION_FAILED,
				HttpStatus.BAD_REQUEST
			);
		}
		
		if (!validHours(startsAt, endsAt)) {
			throw new BookingRuleException(
				"Outside of working hours.",
				ErrorCode.OUT_OF_HOURS,
				HttpStatus.BAD_REQUEST
			);
		}
	}
	
	/// MARK: requireFuture()
	public void requireFuture(Booking booking) {
		if (!booking.getStartsAt().isAfter(now())) {
			throw new BookingRuleException(
				"Starting time is too early.",
				ErrorCode.VALIDATION_FAILED,
				HttpStatus.BAD_REQUEST
			);
		}
	}
	
	/// MARK: saveOrConflict()
	public Booking saveOrConflict(Booking booking) {
		try {
			return bookingRepository.save(booking);
		} catch (CannotAcquireLockException | DataIntegrityViolationException e) {
			throw new OverlapConflictException(ErrorCode.BOOKING_CONFLICT, HttpStatus.CONFLICT, e.getMessage());
		}
	}
	
	private void publishCalendarEvent(Booking booking, @SuppressWarnings("SameParameterValue") Boolean cancelled) {
		String desciption = Objects.toString(booking.getPurpose(), "") +
		                    "\nBooked by: " + booking.getUser().getName();
		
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
	
	@Transactional
	/// MARK: cancelFutureBookings()
	public int cancelFutureBookings(User owner, User actor) {
		val bookings = bookingRepository.findByUser_IdAndStatusAndStartsAtAfter(owner.getId(), BookingStatus.CONFIRMED, now());
		
		bookings.forEach(b -> {
			b.setStatus(BookingStatus.CANCELLED);
			b.setCancelledAt(now());
			b.setCancelledBy(actor);
			
			publishCalendarEvent(b,true);
		});
		
		bookingRepository.saveAll(bookings);
		
		return bookings.size();
	}
}
