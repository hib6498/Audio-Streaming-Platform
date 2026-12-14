package archfixture.b;

import org.springframework.web.bind.annotation.RestController;

/** A well-behaved controller: no rule may flag it. */
@RestController
public class PlainController {
  String text;
}
