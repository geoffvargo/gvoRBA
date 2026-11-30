package com.geoffvargo.gvorbabackend.config;

import com.geoffvargo.gvorbabackend.models.*;
import com.geoffvargo.gvorbabackend.models.Role;
import com.geoffvargo.gvorbabackend.repos.*;

import org.springframework.boot.*;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.*;

import java.time.*;
import java.util.*;

@Configuration
public class BaseSeedData {
	/**
	 * Creates {@code ROLE_USER}, {@code ROLE_ADMIN} and the sample rooms if they are missing.
	 * Runs before {@link DevSeedData#seedDemoAccounts}.
	 */
	@Bean
	@Order(1)
	CommandLineRunner seedRolesAndRooms(RoleRepository roleRepository, RoomRepository roomRepository) {
		return args -> {
			ensureRole(roleRepository, AppRole.ROLE_USER);
			ensureRole(roleRepository, AppRole.ROLE_ADMIN);
			
			if (roomRepository.findAll().isEmpty()) {
				roomRepository.saveAll(List.of(
					new Room("Cedar Conference Room", "Building A, Floor 2", 12,
						List.of("Projector", "Whiteboard", "Video Conferencing", "WiFi"),
						true, LocalDate.of(2024, 3, 15).atStartOfDay()),
					new Room("Summit Boardroom", "Building B, Floor 5", 20,
						List.of("4K Display", "Surround Sound", "Climate Control", "WiFi", "Coffee Station"),
						true, LocalDate.of(2024, 6, 1).atStartOfDay()),
					new Room("Birch Huddle Space", "Building A, Floor 1", 4,
						List.of("Whiteboard", "WiFi"),
						false, LocalDate.of(2023, 11, 20).atStartOfDay()),
					new Room("Horizon Training Room", "Building C, Floor 3", 30,
						List.of("Projector", "Microphone", "Recording Equipment", "WiFi", "Whiteboard"),
						true, LocalDate.of(2024, 1, 8).atStartOfDay()),
					new Room("Ember Focus Pod", "Building B, Floor 2", 2,
						List.of("WiFi", "Noise Cancellation"),
						true, LocalDate.of(2024, 9, 30).atStartOfDay())
				));
			}
		};
	}
	
	/**
	 * Returns the role with this name, creating it first if it doesn't exist.
	 */
	static Role ensureRole(RoleRepository roleRepository, AppRole roleName) {
		return roleRepository.findByRoleName(roleName).orElseGet(
			() -> roleRepository.save(new Role(roleName))
		);
	}
}
