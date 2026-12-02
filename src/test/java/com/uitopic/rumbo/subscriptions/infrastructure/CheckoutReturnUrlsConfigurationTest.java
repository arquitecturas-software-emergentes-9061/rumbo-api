package com.uitopic.rumbo.subscriptions.infrastructure;

import com.uitopic.rumbo.subscriptions.application.ports.PaymentGateway.CheckoutRequest;
import com.uitopic.rumbo.subscriptions.domain.model.valueobjects.Money;
import com.uitopic.rumbo.subscriptions.domain.model.valueobjects.PlanCode;
import com.uitopic.rumbo.subscriptions.infrastructure.payments.PaymentGatewayConfiguration;
import com.uitopic.rumbo.subscriptions.infrastructure.payments.UnavailablePaymentGateway;
import com.uitopic.rumbo.subscriptions.infrastructure.payments.stripe.StripePaymentGateway;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.env.PropertiesPropertySourceLoader;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The real configuration files: local development keeps returning to localhost with only a warning, and the demo
 * profile on Render returns to the deployed web app and refuses to start with a localhost return URL.
 */
@ExtendWith(OutputCaptureExtension.class)
class CheckoutReturnUrlsConfigurationTest {
  private static final String WEB = "https://rumbo-web-rho.vercel.app/subscriptions/payment-result?status=";
  // Synthetic non-credential input; the gateway is never called.
  private static final String TEST_KEY = "sk_test_" + "unit-placeholder";

  @Test
  void localDevelopmentStillReturnsToLocalhostAndOnlyWarns(CapturedOutput output) throws IOException {
    var gateway = gatewayOf(environment(false, Map.of()));

    var params = gateway.buildParams(request(UUID.fromString("3e1b1f0c-3e12-49e5-93fc-1c644cfcfa7e")));
    assertThat(params.getSuccessUrl()).isEqualTo("http://localhost:4200/subscriptions/payment-result?status=success"
        + "&orderId=3e1b1f0c-3e12-49e5-93fc-1c644cfcfa7e");
    assertThat(params.getCancelUrl()).startsWith("http://localhost:4200/");
    assertThat(output).contains("CHECKOUT_SUCCESS_URL").contains("CHECKOUT_CANCEL_URL");
  }

  @Test
  void theDemoReturnsToTheDeployedWebAppWithTheOrder(CapturedOutput output) throws IOException {
    UUID order = UUID.randomUUID();
    var params = gatewayOf(environment(true, Map.of())).buildParams(request(order));

    assertThat(params.getSuccessUrl()).isEqualTo(WEB + "success&orderId=" + order);
    assertThat(params.getCancelUrl()).isEqualTo(WEB + "cancelled&orderId=" + order);
    assertThat(output).doesNotContain("points to this machine");
  }

  @Test
  void theDemoTakesTheDashboardValuesFirst() throws IOException {
    UUID order = UUID.randomUUID();
    var params = gatewayOf(environment(true, Map.of(
        "CHECKOUT_SUCCESS_URL", "https://clinic.example.test/ok?order={ORDER_ID}",
        "CHECKOUT_CANCEL_URL", "https://clinic.example.test/ko?order={ORDER_ID}"))).buildParams(request(order));

    assertThat(params.getSuccessUrl()).isEqualTo("https://clinic.example.test/ok?order=" + order);
    assertThat(params.getCancelUrl()).isEqualTo("https://clinic.example.test/ko?order=" + order);
  }

  @Test
  void theDemoRefusesToStartWithALocalhostReturnUrl() throws IOException {
    var success = environment(true, Map.of("CHECKOUT_SUCCESS_URL",
        "http://localhost:4200/subscriptions/payment-result?status=success&orderId={ORDER_ID}"));
    var cancel = environment(true, Map.of("CHECKOUT_CANCEL_URL",
        "http://127.0.0.1:4200/subscriptions/payment-result?status=cancelled&orderId={ORDER_ID}"));

    assertThatThrownBy(() -> new PaymentGatewayConfiguration().paymentGateway(success))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("CHECKOUT_SUCCESS_URL");
    assertThatThrownBy(() -> new PaymentGatewayConfiguration().paymentGateway(cancel))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("CHECKOUT_CANCEL_URL");
  }

  @Test
  void withoutStripeNothingIsChecked() throws IOException {
    var environment = environment(true, Map.of("STRIPE_SECRET_KEY", "",
        "CHECKOUT_SUCCESS_URL", "http://localhost:4200/no-order"));

    assertThat(new PaymentGatewayConfiguration().paymentGateway(environment))
        .isInstanceOf(UnavailablePaymentGateway.class);
  }

  private static StripePaymentGateway gatewayOf(StandardEnvironment environment) {
    return (StripePaymentGateway) new PaymentGatewayConfiguration().paymentGateway(environment);
  }

  /**
   * The application properties, plus the demo profile when asked, resolved against the given variables only: the
   * variables of the machine running the tests are left out, so a local .env or shell cannot change the result.
   */
  private static StandardEnvironment environment(boolean demo, Map<String, Object> variables) throws IOException {
    var environment = new StandardEnvironment();
    MutablePropertySources sources = environment.getPropertySources();
    sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
    sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
    var given = new java.util.HashMap<String, Object>(Map.of("STRIPE_SECRET_KEY", TEST_KEY));
    given.putAll(variables);
    sources.addFirst(new MapPropertySource("variables", given));
    var loader = new PropertiesPropertySourceLoader();
    if (demo) {
      sources.addLast(loader.load("demo", new ClassPathResource("application-rumbo-api-demo.properties")).getFirst());
    }
    sources.addLast(loader.load("application", new ClassPathResource("application.properties")).getFirst());
    return environment;
  }

  private static CheckoutRequest request(UUID order) {
    return new CheckoutRequest(order, UUID.randomUUID(), PlanCode.BASIC, new Money(new BigDecimal("39.90"), "PEN"));
  }
}
