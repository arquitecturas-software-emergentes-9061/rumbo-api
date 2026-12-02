package com.uitopic.rumbo.subscriptions.infrastructure;

import com.uitopic.rumbo.subscriptions.infrastructure.payments.CheckoutReturnUrls;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The return pages of the Stripe checkout: a localhost URL stops the deployed demo and is only logged locally. */
@ExtendWith(OutputCaptureExtension.class)
class CheckoutReturnUrlsTest {
  private static final String PROPERTY = "rumbo.subscriptions.checkout.success-url";
  private static final String VARIABLE = "CHECKOUT_SUCCESS_URL";
  private static final String PATH = "/subscriptions/payment-result?status=success&orderId={ORDER_ID}";

  @ParameterizedTest
  @ValueSource(strings = {"http://localhost:4200", "https://LOCALHOST", "http://localhost.:4200", "http://app.localhost",
      "http://127.0.0.1:4200", "http://127.10.0.1", "http://0.0.0.0:4200", "http://[::1]:4200",
      "http://[0:0:0:0:0:0:0:1]", "http://[::]:4200"})
  void aLocalUrlStopsTheStartWhereOnlyPublicUrlsAreAllowed(String origin) {
    assertThatThrownBy(() -> CheckoutReturnUrls.check(PROPERTY, VARIABLE, origin + PATH, true))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining(PROPERTY).hasMessageContaining(VARIABLE).hasMessageContaining(origin)
        .hasMessageContaining("points to this machine");
  }

  @Test
  void aLocalUrlIsOnlyLoggedWhileDeveloping(CapturedOutput output) {
    assertThatCode(() -> CheckoutReturnUrls.check(PROPERTY, VARIABLE, "http://localhost:4200" + PATH, false))
        .doesNotThrowAnyException();
    assertThat(output).contains("WARN").contains(VARIABLE).contains("points to this machine");
  }

  @ParameterizedTest
  @ValueSource(strings = {"https://rumbo-web-rho.vercel.app", "http://clinic.example.test:8080",
      "https://localhost-clinic.example.test", "https://127.example.test", "http://10.0.0.5"})
  void aPublicUrlPassesSilently(String origin, CapturedOutput output) {
    assertThatCode(() -> CheckoutReturnUrls.check(PROPERTY, VARIABLE, origin + PATH, true)).doesNotThrowAnyException();
    assertThat(output).doesNotContain(VARIABLE);
  }

  @Test
  void aUrlWithoutTheOrderIsAlwaysRejected() {
    for (boolean publicOnly : new boolean[] {true, false}) {
      assertThatThrownBy(() -> CheckoutReturnUrls.check(PROPERTY, VARIABLE,
          "https://rumbo-web-rho.vercel.app/subscriptions/payment-result?status=success", publicOnly))
          .isInstanceOf(IllegalStateException.class).hasMessageContaining("{ORDER_ID}").hasMessageContaining(VARIABLE);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"/subscriptions/payment-result?orderId={ORDER_ID}",
      "ftp://rumbo-web-rho.vercel.app/?orderId={ORDER_ID}", "rumbo-web-rho.vercel.app/?orderId={ORDER_ID}",
      "https://rumbo web.app/?orderId={ORDER_ID}", "https:///?orderId={ORDER_ID}"})
  void aUrlThatIsNotAnAbsoluteWebAddressIsAlwaysRejected(String url) {
    for (boolean publicOnly : new boolean[] {true, false}) {
      assertThatThrownBy(() -> CheckoutReturnUrls.check(PROPERTY, VARIABLE, url, publicOnly))
          .isInstanceOf(IllegalStateException.class).hasMessageContaining(VARIABLE).hasMessageContaining(url);
    }
  }

  @Test
  void aMissingUrlIsAlwaysRejected() {
    for (String url : new String[] {null, "", "   "}) {
      assertThatThrownBy(() -> CheckoutReturnUrls.check(PROPERTY, VARIABLE, url, false))
          .isInstanceOf(IllegalStateException.class).hasMessageContaining("is empty");
    }
  }
}
