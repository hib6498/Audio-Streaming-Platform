package org.hib6498.audio_streaming.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ApiExceptionHandler;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

class PageParamsTest {

    // ---- the rules ----

    @Test
    void defaults_are_page_0_and_size_20() {
        PageParams params = PageParams.of(null, null);

        assertThat(params.page()).isZero();
        assertThat(params.size()).isEqualTo(20);
    }

    @Test
    void a_size_above_the_maximum_is_clamped_not_rejected() {
        assertThat(PageParams.of(0, 100).size()).isEqualTo(100);
        assertThat(PageParams.of(0, 101).size()).isEqualTo(100);
        assertThat(PageParams.of(0, Integer.MAX_VALUE).size()).isEqualTo(100);
    }

    @Test
    void given_values_are_kept() {
        PageParams params = PageParams.of(3, 50);

        assertThat(params.page()).isEqualTo(3);
        assertThat(params.size()).isEqualTo(50);
    }

    @Test
    void a_negative_page_is_malformed() {
        assertThatThrownBy(() -> PageParams.of(-1, 20))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.MALFORMED_REQUEST));
    }

    @Test
    void a_size_below_one_is_malformed() {
        assertThatThrownBy(() -> PageParams.of(0, 0))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo(ErrorCode.MALFORMED_REQUEST));
        assertThatThrownBy(() -> PageParams.of(0, -5)).isInstanceOf(ApiException.class);
    }

    @Test
    void it_builds_a_pageable_with_the_given_sort() {
        Pageable pageable =
                PageParams.of(2, 10).toPageable(Sort.by(Sort.Direction.DESC, "createdAt"));

        assertThat(pageable).isEqualTo(PageRequest.of(2, 10, Sort.by(Sort.Direction.DESC, "createdAt")));
    }

    // ---- through HTTP: bad values become 400 problem+json ----

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc =
                MockMvcBuilders.standaloneSetup(new PagingController())
                        .setControllerAdvice(new ApiExceptionHandler())
                        .build();
    }

    @Test
    void no_parameters_use_the_defaults() throws Exception {
        mvc.perform(get("/test/page")).andExpect(status().isOk()).andExpect(content().string("0,20"));
    }

    @Test
    void parameters_are_read_and_the_size_is_clamped() throws Exception {
        mvc.perform(get("/test/page?page=2&size=50")).andExpect(content().string("2,50"));
        mvc.perform(get("/test/page?size=1000")).andExpect(content().string("0,100"));
    }

    @Test
    void a_negative_page_or_a_zero_size_is_400_malformed_request() throws Exception {
        mvc.perform(get("/test/page?page=-1"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        mvc.perform(get("/test/page?size=0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void a_value_that_is_not_a_number_is_400_malformed_request() throws Exception {
        mvc.perform(get("/test/page?page=abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
        mvc.perform(get("/test/page?size=1.5"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @RestController
    @RequestMapping("/test")
    static class PagingController {
        @GetMapping("/page")
        String page(
                @RequestParam(required = false) Integer page,
                @RequestParam(required = false) Integer size) {
            PageParams params = PageParams.of(page, size);
            return params.page() + "," + params.size();
        }
    }
}
