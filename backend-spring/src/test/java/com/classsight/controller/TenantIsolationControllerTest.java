package com.classsight.controller;

import com.classsight.entity.Tenant;
import com.classsight.entity.User;
import com.classsight.exception.ResourceNotFoundException;
import com.classsight.repository.ClassSectionRepository;
import com.classsight.repository.RoomRepository;
import com.classsight.repository.TenantRepository;
import com.classsight.repository.UserRepository;
import com.classsight.service.AttendanceReviewService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;

import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantIsolationControllerTest {

    @Test
    void authMeReturnsTenantObjectAndRole() throws Exception {
        UserRepository userRepo = mock(UserRepository.class);
        TenantRepository tenantRepo = mock(TenantRepository.class);
        AuthController controller = new AuthController();
        ReflectionTestUtils.setField(controller, "userRepository", userRepo);
        ReflectionTestUtils.setField(controller, "tenantRepository", tenantRepo);

        User teacher = new User();
        teacher.setId(6L);
        teacher.setUsername("teacher");
        teacher.setFullName("Teacher User");
        teacher.setEmail("teacher@classsight.com");
        teacher.setRole(User.Role.TEACHER);
        teacher.setTenantId(1L);

        Tenant demo = new Tenant();
        demo.setId(1L);
        demo.setName("Demo Institution");
        demo.setSlug("demo");

        when(userRepo.findByUsername("teacher")).thenReturn(Optional.of(teacher));
        when(tenantRepo.findById(1L)).thenReturn(Optional.of(demo));

        org.springframework.security.core.userdetails.User principal =
                new org.springframework.security.core.userdetails.User("teacher", "x", java.util.List.of());
        Authentication auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        mockMvc.perform(get("/auth/me").principal(auth).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("TEACHER")))
                .andExpect(jsonPath("$.tenant.id", is(1)))
                .andExpect(jsonPath("$.tenant.name", is("Demo Institution")))
                .andExpect(jsonPath("$.tenant.slug", is("demo")));
    }

    @Test
    void authMeReturnsNullTenantForPlatformOwner() throws Exception {
        UserRepository userRepo = mock(UserRepository.class);
        TenantRepository tenantRepo = mock(TenantRepository.class);
        AuthController controller = new AuthController();
        ReflectionTestUtils.setField(controller, "userRepository", userRepo);
        ReflectionTestUtils.setField(controller, "tenantRepository", tenantRepo);

        User owner = new User();
        owner.setId(99L);
        owner.setUsername("owner");
        owner.setFullName("Platform Owner");
        owner.setEmail("owner@classsight.com");
        owner.setRole(User.Role.PLATFORM_OWNER);
        owner.setTenantId(null);

        when(userRepo.findByUsername("owner")).thenReturn(Optional.of(owner));

        org.springframework.security.core.userdetails.User principal =
                new org.springframework.security.core.userdetails.User("owner", "x", java.util.List.of());
        Authentication auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        mockMvc.perform(get("/auth/me").principal(auth).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("PLATFORM_OWNER")))
                .andExpect(jsonPath("$.tenant").value(nullValue()));
    }

    @Test
    void foreignSessionReviewReturns404Not403() throws Exception {
        AttendanceReviewService reviewService = mock(AttendanceReviewService.class);
        UserRepository userRepo = mock(UserRepository.class);
        User tenantBUser = new User();
        tenantBUser.setId(20L);
        tenantBUser.setUsername("teacher_b");
        tenantBUser.setRole(User.Role.TEACHER);
        tenantBUser.setTenantId(2L);

        when(userRepo.findByUsername("teacher_b")).thenReturn(Optional.of(tenantBUser));
        when(reviewService.getReview(44L, tenantBUser)).thenThrow(new ResourceNotFoundException("Session not found"));

        AttendanceReviewController controller = new AttendanceReviewController(reviewService, userRepo);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ReviewExceptionHandler())
                .build();

        mockMvc.perform(get("/api/attendance-sessions/44/review")
                        .principal(() -> "teacher_b")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error", is("NOT_FOUND")));
    }

    @Test
    void foreignRoomUpdateReturns404() throws Exception {
        RoomRepository roomRepo = mock(RoomRepository.class);
        when(roomRepo.findById(1L)).thenReturn(Optional.empty());

        AdminRoomController controller = new AdminRoomController();
        ReflectionTestUtils.setField(controller, "roomRepository", roomRepo);

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .build();

        mockMvc.perform(put("/admin/rooms/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renamed\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void foreignClassSectionOnStudentsListReturns404Not403() throws Exception {
        ClassSectionRepository sectionRepo = mock(ClassSectionRepository.class);
        UserRepository userRepo = mock(UserRepository.class);
        User actor = new User();
        actor.setId(20L);
        actor.setUsername("teacher_b");
        actor.setRole(User.Role.TEACHER);
        actor.setTenantId(2L);

        when(userRepo.findByUsername("teacher_b")).thenReturn(Optional.of(actor));
        when(sectionRepo.existsById(1L)).thenReturn(false);

        StudentController controller = new StudentController();
        ReflectionTestUtils.setField(controller, "userRepository", userRepo);
        ReflectionTestUtils.setField(controller, "classSectionRepository", sectionRepo);

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
        mockMvc.perform(get("/students?classSectionId=1").principal(() -> "teacher_b"))
                .andExpect(status().isNotFound());
    }
}
