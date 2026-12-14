package archfixture.b;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A use case: a @Service with a transaction. No rule may flag it. */
@Service
public class GoodUseCase {
  @Transactional
  public void run() {}
}
