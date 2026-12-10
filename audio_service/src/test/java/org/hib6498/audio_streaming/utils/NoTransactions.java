package org.hib6498.audio_streaming.utils;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * A transaction manager for plain unit tests: it opens nothing, but it knows whether a
 * "transaction" is open, so a test can assert that something (a call to another service, a file in
 * storage) happens while none is. Use {@link #template()} where a use case wants a
 * {@code TransactionTemplate}.
 */
public final class NoTransactions implements PlatformTransactionManager {
  private int open;
  private int started;

  public TransactionTemplate template() {
    return new TransactionTemplate(this);
  }

  /** Whether a transaction is open right now. */
  public boolean isOpen() {
    return open > 0;
  }

  /** How many transactions have been started so far. */
  public int started() {
    return started;
  }

  @Override
  public TransactionStatus getTransaction(TransactionDefinition definition) {
    open++;
    started++;
    return new SimpleTransactionStatus();
  }

  @Override
  public void commit(TransactionStatus status) {
    open--;
  }

  @Override
  public void rollback(TransactionStatus status) {
    open--;
  }
}
