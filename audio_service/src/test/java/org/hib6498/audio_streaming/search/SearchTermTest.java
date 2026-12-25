package org.hib6498.audio_streaming.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.hib6498.audio_streaming.exceptions.ApiException;
import org.junit.jupiter.api.Test;

class SearchTermTest {
  @Test
  void the_text_is_trimmed_and_lowercased() {
    assertThat(SearchTerm.parse("  Ada ")).isEqualTo(new SearchTerm("ada", false));
  }

  @Test
  void a_leading_at_sign_means_username_and_is_not_part_of_the_text() {
    assertThat(SearchTerm.parse("@Ada_L")).isEqualTo(new SearchTerm("ada_l", true));
  }

  @Test
  void too_short_and_too_long_are_rejected() {
    for (String raw : new String[] {"", "a", "@a", "a".repeat(51)}) {
      assertThatThrownBy(() -> SearchTerm.parse(raw)).isInstanceOf(ApiException.class);
    }
  }
}
