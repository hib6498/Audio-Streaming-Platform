package archfixture.b;

import org.springframework.amqp.rabbit.core.RabbitTemplate;

/** Sends a record: no rule may flag it. */
public class RecordMessageSender {
  RabbitTemplate template;

  public void send(Message message) {}

  public record Message(String text) {}
}
