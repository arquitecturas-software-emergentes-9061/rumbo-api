package com.uitopic.rumbo.subscriptions.infrastructure.payments;

import com.uitopic.rumbo.subscriptions.application.ports.PaymentGateway;
import com.uitopic.rumbo.subscriptions.infrastructure.payments.stripe.StripePaymentGateway;
import com.uitopic.rumbo.subscriptions.domain.model.valueobjects.PlanCode;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import java.util.Map;
@Configuration
public class PaymentGatewayConfiguration {
  @Bean
  public PaymentGateway paymentGateway(Environment environment) {
    String key = environment.getProperty("rumbo.subscriptions.stripe.secret-key", "");
    if (key.isEmpty()) return new UnavailablePaymentGateway();
    // Only the deployed demo turns this on (application-rumbo-api-demo.properties); local development keeps localhost.
    boolean publicOnly = environment.getProperty(PUBLIC_RETURN_URLS, Boolean.class, false);
    String successUrl = environment.getRequiredProperty(SUCCESS_URL);
    String cancelUrl = environment.getRequiredProperty(CANCEL_URL);
    CheckoutReturnUrls.check(SUCCESS_URL, "CHECKOUT_SUCCESS_URL", successUrl, publicOnly);
    CheckoutReturnUrls.check(CANCEL_URL, "CHECKOUT_CANCEL_URL", cancelUrl, publicOnly);
    return new StripePaymentGateway(key, Map.of(
      PlanCode.BASIC, environment.getRequiredProperty("rumbo.subscriptions.stripe.prices.BASIC"),
      PlanCode.PROFESSIONAL, environment.getRequiredProperty("rumbo.subscriptions.stripe.prices.PROFESSIONAL"),
      PlanCode.ENTERPRISE, environment.getRequiredProperty("rumbo.subscriptions.stripe.prices.ENTERPRISE")),
      successUrl, cancelUrl);
  }

  static final String SUCCESS_URL = "rumbo.subscriptions.checkout.success-url";
  static final String CANCEL_URL = "rumbo.subscriptions.checkout.cancel-url";
  static final String PUBLIC_RETURN_URLS = "rumbo.subscriptions.checkout.require-public-return-urls";
}
