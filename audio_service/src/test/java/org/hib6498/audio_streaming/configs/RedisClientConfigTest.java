package org.hib6498.audio_streaming.configs;

import static org.assertj.core.api.Assertions.assertThat;

import io.lettuce.core.ClientOptions;
import org.junit.jupiter.api.Test;

class RedisClientConfigTest {
  @Test
  void commands_are_rejected_while_disconnected() {
    ClientOptions.Builder options = ClientOptions.builder();

    new RedisClientConfig().rejectCommandsWhileDisconnected().customize(options);

    assertThat(options.build().getDisconnectedBehavior())
        .isEqualTo(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
  }
}
