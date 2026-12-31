package de.hhu.stups.xml2b;

import com.sun.xml.xsom.XmlString;
import de.be4.classicalb.core.parser.node.Node;
import de.be4.classicalb.core.parser.util.PrettyPrinter;
import de.hhu.stups.xml2b.bTypes.*;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Conversion of single XML values to B expressions.
 */
public class BTypesTest {

	private static String print(Node node) {
		return PrettyPrinter.getPrettyPrint(node).strip();
	}

	private static BEnumSet enumSet(String... values) {
		return new BEnumSet("Color", new HashSet<>(List.of(values)));
	}

	static Stream<Arguments> types() {
		return Stream.of(
				Arguments.of(new BBoolAttributeType("a"), "XmlBool", "BOOL", "true", "TRUE"),
				Arguments.of(new BIntegerAttributeType("a"), "XmlInteger", "INTEGER", "-42", "-42"),
				Arguments.of(new BRealAttributeType("a"), "XmlReal", "REAL", "1.50", "1.5"),
				Arguments.of(new BFloatAttributeType("a"), "XmlFloat", "FLOAT", "0.25", "0.25"),
				Arguments.of(new BStringAttributeType("a"), "XmlString", "STRING", "some text", "\"some text\""),
				Arguments.of(new BEnumSetAttributeType("a", enumSet("red")), "XmlColor", "Color", "red", "Color_red")
		);
	}

	@ParameterizedTest(name = "{1}")
	@MethodSource("types")
	void testTypes(BAttributeType type, String constructor, String set, String data, String expected) {
		Assertions.assertEquals("a", type.getAttributeName());
		Assertions.assertEquals(constructor, type.getIdentifier());
		Assertions.assertEquals(set, type.getTypeString());
		Assertions.assertEquals(set, print(type.getSetExpression()));
		Assertions.assertEquals(expected, print(type.getRawExpression(data)));
		Assertions.assertEquals(constructor + "(" + expected + ")", print(type.getFunctionExpression(data)));
		Assertions.assertEquals("(\"a\", " + constructor + "(" + expected + "))", print(type.getDataExpression(data)));
		Assertions.assertTrue(type.toString().startsWith(constructor + "("), type.toString());
	}

	@Test
	void testContentHasNoAttributeName() {
		Assertions.assertEquals("XmlInteger(1)", print(new BIntegerAttributeType(null).getDataExpression("1")));
	}

	@Test
	void testBooleans() {
		BBoolAttributeType type = new BBoolAttributeType("a");
		Assertions.assertEquals("TRUE", print(type.getRawExpression("1")));
		Assertions.assertEquals("FALSE", print(type.getRawExpression("0")));
		Assertions.assertEquals("FALSE", print(type.getRawExpression("false")));
		Assertions.assertThrows(IllegalArgumentException.class, () -> type.getRawExpression("TRUE"));
	}

	@ParameterizedTest
	@CsvSource({"PT6S,6000.0", "PT0S,0.0", "-PT5S,-5000.0", "P1DT2H,9.36E7", "PT0.0015S,1.5", "PT1M0.5S,60500.0"})
	void testDurationsAreConvertedToMilliseconds(String duration, String expected) {
		Assertions.assertEquals(expected, print(new BRealAttributeType("a", true).getRawExpression(duration)));
	}

	@Test
	void testIntegerWithPlusSign() {
		Assertions.assertEquals("5", print(new BIntegerAttributeType("a").getRawExpression("+5"))); // valid xs:integer
		Assertions.assertEquals("123456789012345678901234567890", print(new BIntegerAttributeType("a").getRawExpression("123456789012345678901234567890")));
	}

	@Test
	void testDefaultAndFixedValue() {
		BAttributeType withDefault = new BStringAttributeType("a");
		Assertions.assertNull(withDefault.getDefaultOrFixedValue());
		withDefault.withDefaultValue(null); // not set in the schema
		withDefault.withFixedValue(null);
		Assertions.assertNull(withDefault.getDefaultOrFixedValue());
		withDefault.withDefaultValue(new XmlString("d"));
		Assertions.assertEquals("d", withDefault.getDefaultOrFixedValue());
		Assertions.assertThrows(IllegalStateException.class, () -> withDefault.withFixedValue(new XmlString("f")));

		BAttributeType withFixed = new BStringAttributeType("a");
		withFixed.withFixedValue(new XmlString("f"));
		Assertions.assertEquals("f", withFixed.getDefaultOrFixedValue());
		Assertions.assertThrows(IllegalStateException.class, () -> withFixed.withDefaultValue(new XmlString("d")));
	}

	@Test
	void testClosedEnumSet() {
		BEnumSet set = enumSet("red", "dark~blue");
		BEnumSetAttributeType type = new BEnumSetAttributeType("a", set);
		Assertions.assertEquals("`Color_dark~blue`", print(type.getRawExpression("dark.blue"))); // dots are escaped
		Assertions.assertThrows(IllegalArgumentException.class, () -> type.getRawExpression("green"));
		Assertions.assertEquals(Set.of("red", "dark~blue"), set.getEnumValues());
	}

	@Test
	void testExtensibleEnumSet() {
		BEnumSet set = enumSet("red");
		set.setExtensible();
		BEnumSetAttributeType type = new BEnumSetAttributeType("a", set);
		Assertions.assertEquals("Color", print(type.getSetExpression()));
		Assertions.assertEquals("Color_green", print(type.getRawExpression("green")));
		Assertions.assertEquals(Set.of("red", "green"), set.getEnumValues()); // new value is added to the set
	}

	@Test
	void testEnumSetWithBuiltInValues() {
		// the set also allows e.g. numbers: strings are used instead of set elements
		BEnumSet set = enumSet("red");
		set.setAllowBuiltIn();
		BEnumSetAttributeType type = new BEnumSetAttributeType("a", set);
		Assertions.assertEquals("STRING", print(type.getSetExpression()));
		Assertions.assertEquals("\"4.5\"", print(type.getRawExpression("4.5")));
		Assertions.assertEquals(Set.of("red"), set.getEnumValues());
	}

	@Test
	void testEnumSetEquality() {
		BEnumSet set = enumSet("red");
		Assertions.assertEquals(set, set);
		Assertions.assertEquals(set, enumSet("green")); // identified by name
		Assertions.assertEquals(set.hashCode(), enumSet("green").hashCode());
		Assertions.assertNotEquals(set, new BEnumSet("Shape", Set.of("red")));
		Assertions.assertNotEquals("Color", set);
		Assertions.assertEquals("Color_", set.getPrefix());
		Assertions.assertEquals("ENUM_SET(Color; extensible:false; allowBuiltIn:false; [red])", set.toString());
	}
}
