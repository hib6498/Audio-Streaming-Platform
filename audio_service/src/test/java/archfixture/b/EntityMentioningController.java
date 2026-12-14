package archfixture.b;

import archfixture.a.OwnedEntity;
import org.springframework.web.bind.annotation.RestController;

/** Breaks the rule that a controller never mentions an entity. */
@RestController
public class EntityMentioningController {
  OwnedEntity entity;
}
