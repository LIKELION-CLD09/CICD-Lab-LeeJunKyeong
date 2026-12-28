package com.liontech.reservation.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc; // ← 추가 1
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** VersionController의 응답을 확인하는 테스트 (DB 없이 웹 계층만 띄움) */
@WebMvcTest(VersionController.class)
@AutoConfigureMockMvc(addFilters = false) // ← 추가 2: 로그인 검사(보안 필터)를 끄고 응답 내용만 확인
class VersionControllerTest {

    // 실제 서버 없이 HTTP 요청을 흉내 내는 도구
    @Autowired
    private MockMvc mockMvc;

    /** /api/version이 200을 반환하고 version, message 필드가 있는지 확인 */
    @Test
    void versionEndpointReturnsOkAndVersionField() throws Exception {
        mockMvc.perform(get("/api/version"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").exists())
                .andExpect(jsonPath("$.message").exists());
    }
}