package org.hib6498.audio_streaming.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.Optional;
import org.hib6498.audio_streaming.exceptions.ErrorCode;
import org.hib6498.audio_streaming.exceptions.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

/** completing an unknown upload is UPLOAD_NOT_FOUND. */
@ExtendWith(MockitoExtension.class)
class S3StorageServiceNotFoundTest {

  @Mock S3Client s3Client;
  @Mock S3Presigner presigner;
  @Mock StorageStatusRepository storageStatusRepository;
  @InjectMocks S3StorageService service;

  @Test
  void an_unknown_upload_id_is_upload_not_found() {
    when(storageStatusRepository.findById(100L)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.presignedPutRequestComplete(100L))
        .isInstanceOf(NotFoundException.class)
        .satisfies(e ->
            assertThat(((NotFoundException) e).getCode()).isEqualTo(ErrorCode.UPLOAD_NOT_FOUND));
  }
}
