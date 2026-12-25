package org.hib6498.auth_microservice.utils;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public final class AfterCommit {
  private AfterCommit() {}

  /**
   * For side effects that cannot be rolled back, such as deleting files: they must not happen if
   * the commit fails. Without a transaction there is nothing to wait for, so it runs at once.
   */
  public static void run(Runnable action) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      action.run();
      return;
    }
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            action.run();
          }
        });
  }
}
