package org.hib6498.audio_streaming.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

/** the page envelope is {items, page, size, totalItems, totalPages}. */
class PageResponseTest {

    @Test
    void it_copies_the_page_numbers() {
        Page<String> page = new PageImpl<>(List.of("a", "b"), PageRequest.of(1, 2), 5);

        PageResponse<String> response = PageResponse.from(page);

        assertThat(response.items()).containsExactly("a", "b");
        assertThat(response.page()).isEqualTo(1);
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.totalItems()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(3);
    }

    @Test
    void it_maps_the_items() {
        Page<String> page = new PageImpl<>(List.of("a", "b"), PageRequest.of(0, 20), 2);

        PageResponse<Integer> response = PageResponse.from(page, String::length);

        assertThat(response.items()).containsExactly(1, 1);
    }

    @Test
    void an_empty_page_has_no_items_and_no_pages() {
        PageResponse<String> response = PageResponse.from(Page.empty(PageRequest.of(0, 20)));

        assertThat(response.items()).isEmpty();
        assertThat(response.totalItems()).isZero();
        assertThat(response.totalPages()).isZero();
        assertThat(response.size()).isEqualTo(20);
    }

    @Test
    @SuppressWarnings("unchecked")
    void the_json_has_exactly_the_contract_fields() throws Exception {
        Page<String> page = new PageImpl<>(List.of("a"), PageRequest.of(0, 20), 1);

        Map<String, Object> json =
                new ObjectMapper()
                        .readValue(
                                new ObjectMapper().writeValueAsString(PageResponse.from(page)),
                                Map.class);

        assertThat(json.keySet())
                .containsExactlyInAnyOrder("items", "page", "size", "totalItems", "totalPages");
    }
}
