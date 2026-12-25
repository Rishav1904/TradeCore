package com.tradecore;

import static com.tradecore.validation.Rules.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RulesTest {
  @ParameterizedTest
  @ValueSource(strings = {"-1", "0", "1.001", "1e5", ".", "NaN"})
  void invalidMoney(String n) {
    assertThrows(Rejection.class, () -> money(n));
  }

  @ParameterizedTest
  @ValueSource(strings = {"0", "-1", "9223372036854775808", "1.5"})
  void invalidUnits(String n) {
    assertThrows(Rejection.class, () -> quantity(n));
  }
}
