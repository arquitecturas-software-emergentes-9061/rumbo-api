package com.uitopic.rumbo.subscriptions.application.acl;

import com.uitopic.rumbo.subscriptions.application.ports.PaidOrdersReader;
import com.uitopic.rumbo.subscriptions.interfaces.acl.SubscriptionsActivationFacade;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Every paid order activated its plan in the same transaction, so paid orders are the activations. */
@Service
public class SubscriptionsActivationFacadeImpl implements SubscriptionsActivationFacade {
  private final PaidOrdersReader orders;

  public SubscriptionsActivationFacadeImpl(PaidOrdersReader orders) {
    this.orders = orders;
  }

  @Override
  @Transactional(readOnly = true)
  public List<Activation> paidBetween(Instant from, Instant to) {
    return orders.paidBetween(from, to);
  }
}
