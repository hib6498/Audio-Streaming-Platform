package org.hib6498.audio_streaming.search;

import java.util.Locale;
import org.hib6498.audio_streaming.exceptions.ApiException;
import org.hib6498.audio_streaming.exceptions.ErrorCode;

/** What the caller typed, checked and lowercased. A leading {@code @} means "by username". */
record SearchTerm(String text, boolean byUsername) {
  static final int MIN_LENGTH = 2;
  static final int MAX_LENGTH = 50;

  static SearchTerm parse(String raw) {
    String text = raw.strip();
    boolean byUsername = text.startsWith("@");
    if (byUsername) text = text.substring(1).strip();

    int length = text.codePointCount(0, text.length());
    // PostgreSQL rejects the NUL character, which would otherwise surface as a 500.
    if (length < MIN_LENGTH || length > MAX_LENGTH || text.indexOf('\0') >= 0) {
      throw new ApiException(
          ErrorCode.MALFORMED_REQUEST,
          "'q' must be " + MIN_LENGTH + " to " + MAX_LENGTH + " characters.");
    }
    return new SearchTerm(text.toLowerCase(Locale.ROOT), byUsername);
  }
}
