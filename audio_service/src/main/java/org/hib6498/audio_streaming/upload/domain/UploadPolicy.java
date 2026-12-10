package org.hib6498.audio_streaming.upload.domain;

import java.util.ArrayList;
import java.util.List;
import org.hib6498.audio_streaming.domain.InvalidInputException;
import org.hib6498.audio_streaming.domain.Issue;

/** What an upload may be: how big, and of which content types. */
public record UploadPolicy(long maxSizeBytes, List<String> allowedContentTypes) {

  /** Everything wrong with a declared upload, so all of it can be reported at once. */
  public List<Issue> issuesWith(String contentType, long sizeBytes) {
    List<Issue> issues = new ArrayList<>();
    if (!allowedContentTypes.contains(contentType)) {
      issues.add(
          new Issue("contentType", "must be one of: " + String.join(", ", allowedContentTypes)));
    }
    if (sizeBytes > maxSizeBytes) {
      issues.add(new Issue("sizeBytes", "must not exceed " + maxSizeBytes + " bytes"));
    }
    return issues;
  }

  public void require(String contentType, long sizeBytes) {
    List<Issue> issues = issuesWith(contentType, sizeBytes);
    if (!issues.isEmpty()) throw new InvalidInputException(issues);
  }
}
