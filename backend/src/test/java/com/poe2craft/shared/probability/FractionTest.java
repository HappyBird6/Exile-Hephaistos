package com.poe2craft.shared.probability;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigInteger;
import org.junit.jupiter.api.Test;

class FractionTest {
  @Test
  void unreducedSumsRetainExactProductsAndCanonicalHashes() {
    var one = Fraction.of(1, 3).add(Fraction.of(2, 3));
    assertEquals(Fraction.ONE, one);
    assertEquals(one, Fraction.ONE);
    assertNotEquals(one, Fraction.ZERO);
    assertEquals(Fraction.ZERO, one.multiply(Fraction.ZERO));
    var mass = Fraction.of(1, 6).add(Fraction.of(1, 3));
    for (int i = 1; i <= 500; i++) {
      mass = mass.multiply(Fraction.of(2, 9)).add(mass.multiply(Fraction.of(4, 9)));
      if (i % 50 == 0) {
        var expected = new Fraction(BigInteger.TWO.pow(i - 1), BigInteger.valueOf(3).pow(i));
        assertEquals(expected, mass);
        assertEquals(expected.hashCode(), mass.hashCode());
        assertEquals(expected.numerator(), mass.numerator());
        assertEquals(expected.denominator(), mass.denominator());
      }
    }
  }
}
