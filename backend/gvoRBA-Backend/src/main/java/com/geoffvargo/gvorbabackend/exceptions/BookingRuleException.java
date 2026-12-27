package com.geoffvargo.gvorbabackend.exceptions;

import org.springframework.http.*;

import lombok.*;

@Data
public class BookingRuleException extends RuntimeException {
	
	private final ErrorCode code;
	private final HttpStatus status;
	
	public BookingRuleException(String message, ErrorCode code, HttpStatus status) {
		super(message);
		this.code = code;
		this.status = status;
	}
}
