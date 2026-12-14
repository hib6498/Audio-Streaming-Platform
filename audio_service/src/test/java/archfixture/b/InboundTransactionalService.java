package archfixture.b;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Breaks the transaction rule: a @Service, but also a scheduled (inbound) adapter. */
@Service
public class InboundTransactionalService {
  @Scheduled(fixedDelay = 1000)
  @Transactional
  public void tick() {}
}
