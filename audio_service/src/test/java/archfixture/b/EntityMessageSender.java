package archfixture.b;

import archfixture.a.OwnedEntity;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

/** Breaks the message rule: it sends messages and takes an entity as a parameter. */
public class EntityMessageSender {
  RabbitTemplate template;

  public void send(OwnedEntity entity) {}
}
