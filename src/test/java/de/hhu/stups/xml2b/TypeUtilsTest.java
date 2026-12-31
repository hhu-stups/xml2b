package de.hhu.stups.xml2b;

import de.be4.classicalb.core.parser.util.PrettyPrinter;
import de.hhu.stups.xml2b.bTypes.BAttributeType;
import de.hhu.stups.xml2b.readXsd.TypeUtils;
import de.hhu.stups.xml2b.readXsd.XSDElement;
import de.hhu.stups.xml2b.readXsd.XSDReader;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.xml.namespace.QName;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Type mappings as documented in the README.
 */
public class TypeUtilsTest {

	@TempDir
	Path tmp;

	@ParameterizedTest
	@CsvSource({
			"PT6S,XmlReal", "-1,XmlReal", "27.5,XmlReal", "1e3,XmlReal", "+5,XmlReal", ".5,XmlReal", "5.,XmlReal", "-1.5E-3,XmlReal", "' 5 ',XmlReal",
			"true,XmlBool", "false,XmlBool",
			"data,XmlString", "TRUE,XmlString", "'',XmlString", "1.2.3,XmlString", "2026-01-01,XmlString",
			"NaN,XmlString", "INF,XmlString", "Infinity,XmlString", "1e999,XmlString" // no finite number
	})
	void testInferredTypes(String value, String expected) {
		BAttributeType type = TypeUtils.inferAttributeType("a", value);
		Assertions.assertEquals(expected, type.getIdentifier());
		Assertions.assertEquals("a", type.getAttributeName());
	}

	@ParameterizedTest
	@CsvSource({
			"9007199254740992,XmlReal", "9007199254740993,XmlString", // 2^53, 2^53 + 1
			"-9007199254740993,XmlString", "+9007199254740993,XmlString", "' 9007199254740993 ',XmlString",
			"1000000000000000000000,XmlReal", // many digits, but exact
			"3.14159265358979323846,XmlReal", // fractions may be rounded
			"007,XmlString", "00,XmlString", "-05,XmlString", "+05,XmlString", "' 007 ',XmlString", "007.5,XmlString",
			"0,XmlReal", "-0,XmlReal", "0.5,XmlReal", "0e1,XmlReal", "100,XmlReal", "1e05,XmlReal"
	})
	void testDigitsAreNotLost(String value, String expected) {
		Assertions.assertEquals(expected, TypeUtils.inferAttributeType("a", value).getIdentifier());
	}

	@Test
	void testInferredDurationIsConverted() {
		Assertions.assertEquals("6000.0", PrettyPrinter.getPrettyPrint(TypeUtils.inferAttributeType("a", "PT6S").getRawExpression("PT6S")));
	}

	@ParameterizedTest
	@ValueSource(strings = {"1d", "12f", "0x1p3"})
	void testJavaLiteralsAreNoNumbers(String value) {
		Assertions.assertEquals("XmlString", TypeUtils.inferAttributeType("a", value).getIdentifier());
	}

	@ParameterizedTest
	@CsvSource({
			// string types
			"ENTITIES,XmlString", "ENTITY,XmlString", "ID,XmlString", "IDREF,XmlString", "IDREFS,XmlString",
			"language,XmlString", "Name,XmlString", "NCName,XmlString", "NMTOKEN,XmlString", "NMTOKENS,XmlString",
			"normalizedString,XmlString", "string,XmlString", "token,XmlString",
			// date and time types
			"date,XmlString", "dateTime,XmlString", "gDay,XmlString", "gMonth,XmlString", "gMonthDay,XmlString",
			"gYear,XmlString", "gYearMonth,XmlString", "time,XmlString", "duration,XmlReal",
			// numeric types
			"byte,XmlInteger", "decimal,XmlReal", "int,XmlInteger", "integer,XmlInteger", "long,XmlInteger",
			"negativeInteger,XmlInteger", "nonNegativeInteger,XmlInteger", "nonPositiveInteger,XmlInteger",
			"positiveInteger,XmlInteger", "short,XmlInteger", "unsignedLong,XmlInteger", "unsignedInt,XmlInteger",
			"unsignedShort,XmlInteger", "unsignedByte,XmlInteger",
			// misc. types
			"anyURI,XmlString", "base64Binary,XmlString", "boolean,XmlBool", "double,XmlReal", "float,XmlFloat",
			"hexBinary,XmlString", "QName,XmlString", "anySimpleType,XmlString"
	})
	void testXsdTypes(String xsdType, String expected) throws Exception {
		// a: built-in type, b: derived from the built-in type in two steps
		Path xsd = tmp.resolve("types.xsd");
		boolean canBeRestricted = !xsdType.equals("anySimpleType");
		Files.writeString(xsd, """
				<xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
				  <xs:simpleType name="Derived1"><xs:restriction base="xs:%1$s"/></xs:simpleType>
				  <xs:simpleType name="Derived2"><xs:restriction base="Derived1"/></xs:simpleType>
				  <xs:element name="r"><xs:complexType>
				    <xs:attribute name="a" type="xs:%2$s"/>
				    <xs:attribute name="b" type="Derived2"/>
				  </xs:complexType></xs:element>
				  <xs:element name="content" type="xs:%2$s"/>
				</xs:schema>""".formatted(canBeRestricted ? xsdType : "string", xsdType));
		XSDReader reader = new XSDReader(xsd.toFile());
		XSDElement element = reader.getElements().get(List.of(new QName("r")));
		Assertions.assertEquals(expected, element.getAttributeTypes().get("a").getIdentifier());
		Assertions.assertEquals(expected, element.getAttributeTypes().get("b").getIdentifier());
		Assertions.assertEquals(expected, reader.getElements().get(List.of(new QName("content"))).getContentType().getIdentifier());
	}

	@Test
	void testBuildQName() {
		Assertions.assertEquals(new QName("urn:a", "local"), TypeUtils.buildQName("urn:a", "local", "p:local"));
		Assertions.assertEquals(new QName("local"), TypeUtils.buildQName("", "local", "local"));
		Assertions.assertEquals(new QName("p:local"), TypeUtils.buildQName("", "", "p:local")); // not namespace-aware
	}

	@Test
	void testQNameToString() {
		Assertions.assertEquals("", TypeUtils.qNameToString(null));
		Assertions.assertEquals("local", TypeUtils.qNameToString(new QName("urn:a", "local")));
		Assertions.assertEquals("p:local", TypeUtils.qNameToString(new QName("urn:a", "local", "p")));
	}

	@Test
	void testParseFiniteDouble() {
		Assertions.assertEquals("-0.0015", PrettyPrinter.getPrettyPrint(TypeUtils.parseFiniteDouble("-1.5E-3")));
		for (String value : List.of("NaN", "INF", "+INF", "-INF", "1e999", "-1e999")) {
			Assertions.assertThrows(UnsupportedOperationException.class, () -> TypeUtils.parseFiniteDouble(value), value);
		}
	}
}
