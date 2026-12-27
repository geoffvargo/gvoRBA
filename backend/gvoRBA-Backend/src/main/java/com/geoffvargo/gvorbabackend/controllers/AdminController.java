package com.geoffvargo.gvorbabackend.controllers;

import com.geoffvargo.gvorbabackend.models.*;
import com.geoffvargo.gvorbabackend.models.DTOs.*;
import com.geoffvargo.gvorbabackend.models.User;
import com.geoffvargo.gvorbabackend.repos.*;
import com.geoffvargo.gvorbabackend.security.jwt.*;
import com.geoffvargo.gvorbabackend.services.*;

import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.*;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.password.*;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.logging.*;

import lombok.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/users")
public class AdminController {
	public static final Logger LOGGER = Logger.getLogger(AdminController.class.getName());
	
	private final UserRepository userRepository;
	
	private final RoleRepository roleRepository;
	
	private final PasswordEncoder passwordEncoder;
	
	private final BookingService bookingService;
	
	/// MARK: loadAllUsers()
	@GetMapping("/")
	public ResponseEntity<List<User>> loadAllUsers() {
		return ResponseEntity.ok(userRepository.findAll());
	}
	
	/// MARK: getUser()
	@GetMapping("/{id}")
	public ResponseEntity<UserDto> getUser(@PathVariable long id) {
		User user = userRepository.findById(id).orElseThrow(
			() -> new UsernameNotFoundException("User not found with id " + id)
		);
		
		return ResponseEntity.ok(UserDto.fromUser(user));
	}
	
	/// MARK: createUser()
	@PutMapping("/create")
	public ResponseEntity<UserDto> createUser(@RequestBody UserDto userDto) {
		Role role = roleRepository.findByRoleName(userDto.role().roleName()).orElseThrow(
			() -> new UsernameNotFoundException("Role " + userDto.role().roleName() + " not found")
		);
		
		User user = User.builder()
			            .name(userDto.name())
			            .email(userDto.email())
			            .role(role)
			            .authProvider(AuthProvider.LOCAL)
			            .createdOn(new Date())
			            .enabled(true)
			            .password(passwordEncoder.encode(userDto.password()))
			            .build()
			            .withDefaultPrefs();
		
		userRepository.save(user);
		
		return ResponseEntity.ok(UserDto.fromUser(user));
	}
	
	/// MARK: updateUser()
	@PatchMapping("/{id}/update")
	public ResponseEntity<UserDto> updateUser(@PathVariable Long id,
	                                          @RequestBody UserUpdateRequest updateRequest) {
		User user = userRepository.findById(id).orElseThrow(
			() -> new UsernameNotFoundException("User not found!")
		);
		
		user.setEmail(updateRequest.getEmail());
		user.setName(updateRequest.getName());
		user.setRole(updateRequest.getRole());
		user.setEnabled(updateRequest.getEnabled());
		
		userRepository.save(user);
		
		UserDto updatedUserDto = UserDto.fromUser(user);
		
		return ResponseEntity.ok(updatedUserDto);
	}
	
	/// MARK: updateRole()
	@PatchMapping("/{id}/role")
	public ResponseEntity<Role> updateRole(@AuthenticationPrincipal UserDetails userDetails,
	                                       @PathVariable Long id,
	                                       @RequestBody RoleDto roleInput) {
		
		if (Objects.equals(((UserDetailsImpl) userDetails).getId(), id)) {
			throw new DataIntegrityViolationException("Cannot self-promote/demote!");
		}
		
		User user = userRepository.findById(id).orElseThrow(
			() -> new UsernameNotFoundException("User not found!")
		);
		
		Role role = roleRepository.findByRoleName(roleInput.roleName()).orElseThrow(
			() -> new RuntimeException("Role not found!")
		);
		
		user.setRole(role);
		userRepository.save(user);
		
		return ResponseEntity.ok(role);
	}
	
	/// MARK: toggleActive()
	@PatchMapping("/{id}/toggle-active")
	public ResponseEntity<User> toggleActive(@AuthenticationPrincipal UserDetails userDetails,
	                                         @PathVariable Long id) {
		
		if (Objects.equals(((UserDetailsImpl) userDetails).getId(), id)) {
			throw new DataIntegrityViolationException("Cannot self-activate/deactivate!");
		}
		
		User user = userRepository.findById(id).orElseThrow(
			() -> new UsernameNotFoundException("User not found!")
		);
		
		if (!user.getEnabled()) {
			user.setEnabled(true);
			userRepository.save(user);
		} else {
			user.setEnabled(false);
			userRepository.save(user);
			
			User admin = userRepository.findById(((UserDetailsImpl) userDetails).getId()).orElseThrow();
			bookingService.cancelFutureBookings(user, admin);
		}
		
		return ResponseEntity.ok(user);
	}
}
