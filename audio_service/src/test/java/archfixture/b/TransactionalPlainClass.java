package archfixture.b;

import org.springframework.transaction.annotation.Transactional;

/** Breaks the transaction rule: a transaction outside a @Service. */
public class TransactionalPlainClass {
  @Transactional
  public void run() {}
}
