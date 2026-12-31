package de.hhu.stups.xml2b;

import de.be4.classicalb.core.parser.exceptions.BCompoundException;
import de.hhu.stups.xml2b.bTypes.BAttributeType;
import de.hhu.stups.xml2b.bTypes.BEnumSet;
import de.hhu.stups.xml2b.bTypes.BStringAttributeType;
import de.hhu.stups.xml2b.readXsd.XSDElement;
import de.hhu.stups.xml2b.readXsd.XSDReader;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.xml.namespace.QName;
import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Extraction of elements, attributes and enumerated sets from XSD schemas (without ProB).
 */
public class XSDReaderTest {

	@TempDir
	Path tmp;

	private File write(String name, String attributes, String content) throws IOException {
		Path file = tmp.resolve(name);
		Files.writeString(file, "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\" " + attributes + ">\n" + content + "\n</xs:schema>");
		return file.toFile();
	}

	private XSDReader read(String content) throws IOException {
		return new XSDReader(write("schema.xsd", "", content));
	}

	private static List<QName> path(String... names) {
		return Arrays.stream(names).map(QName::new).toList();
	}

	private static Map<String, String> attributeTypes(XSDElement element) {
		return element.getAttributeTypes().entrySet().stream()
				.collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().getIdentifier()));
	}

	// ---------- elements ----------

	@Test
	void testOccurrences() throws Exception {
		Map<List<QName>, XSDElement> elements = read("""
				<xs:element name="r"><xs:complexType><xs:sequence>
				  <xs:element name="once" type="xs:int"/>
				  <xs:element name="twice" type="xs:int" minOccurs="2" maxOccurs="2"/>
				  <xs:element name="optional" type="xs:int" minOccurs="0"/>
				  <xs:element name="many" type="xs:int" maxOccurs="unbounded"/>
				  <xs:choice>
				    <xs:element name="left" type="xs:int"/>
				    <xs:sequence><xs:element name="right" type="xs:int"/></xs:sequence>
				  </xs:choice>
				</xs:sequence></xs:complexType></xs:element>""").getElements();
		Assertions.assertEquals(7, elements.size());

		XSDElement root = elements.get(path("r"));
		Assertions.assertNull(root.getMinOccurs());
		Assertions.assertNull(root.getMaxOccurs());
		Assertions.assertFalse(root.occursExactlyOnce());

		XSDElement once = elements.get(path("r", "once"));
		Assertions.assertTrue(once.occursExactlyOnce());
		Assertions.assertFalse(once.isInChoice());
		Assertions.assertEquals(path("r"), once.getParents());
		Assertions.assertEquals(new QName("once"), once.getQName());

		XSDElement twice = elements.get(path("r", "twice"));
		Assertions.assertEquals(BigInteger.TWO, twice.getMinOccurs());
		Assertions.assertEquals(BigInteger.TWO, twice.getMaxOccurs());

		Assertions.assertFalse(elements.get(path("r", "optional")).occursExactlyOnce());
		Assertions.assertFalse(elements.get(path("r", "many")).occursExactlyOnce());
		for (String name : List.of("left", "right")) { // also for groups nested in the choice
			XSDElement element = elements.get(path("r", name));
			Assertions.assertTrue(element.isInChoice(), name);
			Assertions.assertFalse(element.occursExactlyOnce(), name);
		}
	}

	@Test
	void testNamedGroups() throws Exception {
		Map<List<QName>, XSDElement> elements = read("""
				<xs:group name="Seq"><xs:sequence><xs:element name="a" type="xs:int"/></xs:sequence></xs:group>
				<xs:group name="Choice"><xs:choice><xs:element name="b" type="xs:int"/><xs:element name="c" type="xs:int"/></xs:choice></xs:group>
				<xs:attributeGroup name="Attrs"><xs:attribute name="x" type="xs:boolean"/></xs:attributeGroup>
				<xs:element name="r"><xs:complexType>
				  <xs:sequence><xs:group ref="Seq"/><xs:group ref="Choice"/></xs:sequence>
				  <xs:attributeGroup ref="Attrs"/>
				</xs:complexType></xs:element>
				<xs:element name="all"><xs:complexType><xs:all><xs:element name="d" type="xs:int"/></xs:all></xs:complexType></xs:element>
				""").getElements();
		Assertions.assertFalse(elements.get(path("r", "a")).isInChoice());
		Assertions.assertTrue(elements.get(path("r", "b")).isInChoice());
		Assertions.assertTrue(elements.get(path("r", "c")).isInChoice());
		Assertions.assertFalse(elements.get(path("all", "d")).isInChoice());
		Assertions.assertEquals(Map.of("x", "XmlBool"), attributeTypes(elements.get(path("r"))));
	}

	@Test
	void testSameElementNameWithDifferentParents() throws Exception {
		Map<List<QName>, XSDElement> elements = read("""
				<xs:element name="r"><xs:complexType><xs:sequence>
				  <xs:element name="a"><xs:complexType><xs:sequence><xs:element name="v" type="xs:int"/></xs:sequence></xs:complexType></xs:element>
				  <xs:element name="b"><xs:complexType><xs:sequence><xs:element name="v" type="xs:boolean"/></xs:sequence></xs:complexType></xs:element>
				</xs:sequence></xs:complexType></xs:element>""").getElements();
		Assertions.assertEquals("XmlInteger", elements.get(path("r", "a", "v")).getContentType().getIdentifier());
		Assertions.assertEquals("XmlBool", elements.get(path("r", "b", "v")).getContentType().getIdentifier());
	}

	@Test
	void testRecursiveSchemaTerminates() throws Exception {
		Map<List<QName>, XSDElement> elements = read("""
				<xs:element name="node" type="Node"/>
				<xs:complexType name="Node">
				  <xs:sequence><xs:element name="wrapper" minOccurs="0"><xs:complexType>
				    <xs:sequence><xs:element ref="node" maxOccurs="unbounded"/></xs:sequence>
				  </xs:complexType></xs:element></xs:sequence>
				  <xs:attribute name="v" type="xs:int"/>
				</xs:complexType>""").getElements();
		Assertions.assertEquals(Map.of("v", "XmlInteger"), attributeTypes(elements.get(path("node"))));
		Assertions.assertEquals(Map.of("v", "XmlInteger"), attributeTypes(elements.get(path("node", "wrapper", "node"))));
	}

	@Test
	void testDefaultAndFixedContent() throws Exception {
		Map<List<QName>, XSDElement> elements = read("""
				<xs:element name="d" type="xs:int" default="7"/>
				<xs:element name="f" type="xs:int" fixed="8"/>
				<xs:element name="n" type="xs:int"/>""").getElements();
		Assertions.assertEquals("7", elements.get(path("d")).getContentType().getDefaultOrFixedValue());
		Assertions.assertEquals("8", elements.get(path("f")).getContentType().getDefaultOrFixedValue());
		Assertions.assertNull(elements.get(path("n")).getContentType().getDefaultOrFixedValue());
	}

	// ---------- attributes ----------

	@Test
	void testAttributesOfExtensionAndRestriction() throws Exception {
		Map<List<QName>, XSDElement> elements = read("""
				<xs:complexType name="Base">
				  <xs:attribute name="a" type="xs:decimal"/>
				  <xs:attribute name="b" type="xs:string"/>
				</xs:complexType>
				<xs:complexType name="Extended"><xs:complexContent><xs:extension base="Base">
				  <xs:sequence><xs:element name="child" type="xs:int"/></xs:sequence>
				  <xs:attribute name="c" type="xs:boolean"/>
				</xs:extension></xs:complexContent></xs:complexType>
				<xs:complexType name="Restricted"><xs:complexContent><xs:restriction base="Base">
				  <xs:attribute name="a" type="xs:integer" use="required"/>
				</xs:restriction></xs:complexContent></xs:complexType>
				<xs:element name="base" type="Base"/>
				<xs:element name="extended" type="Extended"/>
				<xs:element name="restricted" type="Restricted"/>""").getElements();
		Assertions.assertEquals(Map.of("a", "XmlReal", "b", "XmlString", "c", "XmlBool"), attributeTypes(elements.get(path("extended"))));
		Assertions.assertTrue(elements.get(path("extended", "child")).occursExactlyOnce());

		XSDElement restricted = elements.get(path("restricted"));
		Assertions.assertEquals(Map.of("a", "XmlInteger", "b", "XmlString"), attributeTypes(restricted));
		Assertions.assertTrue(restricted.getAttributeTypes().get("a").isRequired());

		// child of the subtype can occur below <base xsi:type="Extended">, but does not have to
		Assertions.assertFalse(elements.get(path("base")).getAttributeTypes().get("a").isRequired());
		XSDElement optionalChild = elements.get(path("base", "child"));
		Assertions.assertEquals(BigInteger.ZERO, optionalChild.getMinOccurs());
		Assertions.assertFalse(optionalChild.occursExactlyOnce());
	}

	@Test
	void testAttributeUse() throws Exception {
		Map<String, BAttributeType> types = read("""
				<xs:element name="r"><xs:complexType>
				  <xs:attribute name="req" type="xs:int" use="required"/>
				  <xs:attribute name="def" type="xs:int" default="1"/>
				  <xs:attribute name="fix" type="xs:int" fixed="2"/>
				  <xs:attribute name="pro" type="xs:int" use="prohibited"/>
				  <xs:attribute name="untyped"/>
				  <xs:attribute name="list"><xs:simpleType><xs:list itemType="xs:int"/></xs:simpleType></xs:attribute>
				</xs:complexType></xs:element>""").getElements().get(path("r")).getAttributeTypes();
		Assertions.assertEquals(Set.of("req", "def", "fix", "untyped", "list"), types.keySet());
		Assertions.assertTrue(types.get("req").isRequired());
		Assertions.assertFalse(types.get("def").isRequired());
		Assertions.assertEquals("1", types.get("def").getDefaultOrFixedValue());
		Assertions.assertEquals("2", types.get("fix").getDefaultOrFixedValue());
		Assertions.assertEquals("XmlString", types.get("untyped").getIdentifier());
		Assertions.assertEquals("XmlString", types.get("list").getIdentifier()); // a list of integers is no integer
	}

	// ---------- enumerated sets ----------

	private static final String ENUMS = """
			<xs:simpleType name="Color"><xs:restriction base="xs:string">
			  <xs:enumeration value="red"/><xs:enumeration value="dark.blue"/>
			</xs:restriction></xs:simpleType>
			<xs:simpleType name="Shape"><xs:restriction base="xs:token"><xs:enumeration value="circle"/></xs:restriction></xs:simpleType>
			<xs:simpleType name="Custom"><xs:restriction base="xs:string"><xs:pattern value="x-.*"/></xs:restriction></xs:simpleType>
			<xs:simpleType name="Number"><xs:restriction base="xs:int"><xs:enumeration value="1"/></xs:restriction></xs:simpleType>
			""";

	@Test
	void testEnumSets() throws Exception {
		XSDReader reader = read(ENUMS + """
				<xs:element name="r"><xs:complexType>
				  <xs:attribute name="color" type="Color"/>
				  <xs:attribute name="custom" type="Custom"/>
				  <xs:attribute name="number" type="Number"/>
				</xs:complexType></xs:element>
				<xs:element name="shape" type="Shape"/>""");
		// only enumerations of strings become enumerated sets
		Assertions.assertEquals(Set.of(new QName("Color"), new QName("Shape")), reader.getEnumSets().keySet());
		BEnumSet color = reader.getEnumSets().get(new QName("Color"));
		Assertions.assertEquals(Set.of("red", "dark~blue"), color.getEnumValues());
		Assertions.assertFalse(color.isExtensible());
		Assertions.assertFalse(color.isAllowBuiltIn());
		Assertions.assertEquals(Map.of("color", "XmlColor", "custom", "XmlString", "number", "XmlInteger"),
				attributeTypes(reader.getElements().get(path("r"))));
		Assertions.assertEquals("XmlShape", reader.getElements().get(path("shape")).getContentType().getIdentifier());
	}

	@Test
	void testUnions() throws Exception {
		Map<QName, BEnumSet> enumSets = read(ENUMS + """
				<xs:simpleType name="Closed"><xs:union memberTypes="Color Shape"/></xs:simpleType>
				<xs:simpleType name="Extensible"><xs:union memberTypes="Color Custom"/></xs:simpleType>
				<xs:simpleType name="BuiltIn"><xs:union memberTypes="Color xs:int"/></xs:simpleType>
				<xs:simpleType name="Nested"><xs:union memberTypes="Extensible Shape"/></xs:simpleType>
				<xs:simpleType name="NoEnum"><xs:union memberTypes="xs:int xs:boolean"/></xs:simpleType>
				""").getEnumSets();
		BEnumSet closed = enumSets.get(new QName("Closed"));
		Assertions.assertEquals(Set.of("red", "dark~blue", "circle"), closed.getEnumValues());
		Assertions.assertFalse(closed.isExtensible());
		Assertions.assertFalse(closed.isAllowBuiltIn());

		BEnumSet extensible = enumSets.get(new QName("Extensible"));
		Assertions.assertEquals(Set.of("red", "dark~blue"), extensible.getEnumValues());
		Assertions.assertTrue(extensible.isExtensible());

		Assertions.assertTrue(enumSets.get(new QName("BuiltIn")).isAllowBuiltIn());

		BEnumSet nested = enumSets.get(new QName("Nested"));
		Assertions.assertEquals(Set.of("red", "dark~blue", "circle"), nested.getEnumValues());
		Assertions.assertTrue(nested.isExtensible());

		Assertions.assertFalse(enumSets.containsKey(new QName("NoEnum")));
		Assertions.assertEquals(Set.of("red", "dark~blue"), enumSets.get(new QName("Color")).getEnumValues()); // members are not modified
	}

	@Test
	void testEnumSetsWithSameNameInDifferentNamespaces() throws Exception {
		String type = "<xs:simpleType name=\"Kind\"><xs:restriction base=\"xs:string\"><xs:enumeration value=\"%s\"/></xs:restriction></xs:simpleType>";
		File a = write("a.xsd", "targetNamespace=\"urn:a\"", type.formatted("inA"));
		File b = write("b.xsd", "targetNamespace=\"urn:b\"", type.formatted("inB"));
		Map<QName, BEnumSet> enumSets = new XSDReader(List.of(a, b), Map.of()).getEnumSets();
		BEnumSet kindA = enumSets.get(new QName("urn:a", "Kind")), kindB = enumSets.get(new QName("urn:b", "Kind"));
		Assertions.assertEquals(Set.of("inA"), kindA.getEnumValues());
		Assertions.assertEquals(Set.of("inB"), kindB.getEnumValues());
		Assertions.assertEquals(Set.of("Kind", "Kind_2"), Set.of(kindA.getIdentifier(), kindB.getIdentifier()));
	}

	// ---------- errors ----------

	@Test
	void testMalformedSchema() throws Exception {
		Path malformed = Files.writeString(tmp.resolve("malformed.xsd"), "<xs:schema");
		IllegalArgumentException e = Assertions.assertThrows(IllegalArgumentException.class, () -> new XSDReader(malformed.toFile()));
		Assertions.assertTrue(e.getMessage().contains("malformed.xsd"), e.getMessage());
	}

	@Test
	void testInvalidSchemasAreRejectedByTranslation() throws Exception {
		File xml = Files.writeString(tmp.resolve("data.xml"), "<r/>").toFile();
		File missing = tmp.resolve("missing.xsd").toFile();
		Assertions.assertThrows(BCompoundException.class, () -> new XML2B(xml, missing));
		File unknownType = write("unknown.xsd", "", "<xs:element name=\"r\" type=\"Unknown\"/>");
		Assertions.assertThrows(BCompoundException.class, () -> new XML2B(xml, unknownType));
	}

	// ---------- XSDElement, XSDType ----------

	@Test
	void testElementEquality() {
		XSDElement element = new XSDElement(new QName("a"), path("r"), null, new HashMap<>());
		Assertions.assertEquals(element, element);
		Assertions.assertEquals(element, new XSDElement(new QName("a"), path("r"), new BStringAttributeType(null), new HashMap<>()));
		Assertions.assertEquals(element.hashCode(), new XSDElement(new QName("a"), path("r"), null, new HashMap<>()).hashCode());
		Assertions.assertNotEquals(element, new XSDElement(new QName("b"), path("r"), null, new HashMap<>()));
		Assertions.assertNotEquals(element, new XSDElement(new QName("a"), path("s"), null, new HashMap<>()));
		Assertions.assertNotEquals("a", element);
		Assertions.assertEquals(path("r", "a"), element.getParentsWithThis());
		Assertions.assertEquals(path("r"), element.getParents()); // not modified
		Assertions.assertTrue(element.toString().contains("qName: a, parents: [r]"), element.toString());
	}

	@Test
	void testTypeEquality() {
		XSDReader.XSDType named = new XSDReader.XSDType(new QName("T"), null, Map.of());
		XSDReader.XSDType anonymous = new XSDReader.XSDType(null, null, Map.of());
		Assertions.assertEquals(named, new XSDReader.XSDType(new QName("T"), null, Map.of()));
		Assertions.assertEquals(named.hashCode(), new XSDReader.XSDType(new QName("T"), null, Map.of()).hashCode());
		Assertions.assertNotEquals(named, new XSDReader.XSDType(new QName("U"), null, Map.of()));
		Assertions.assertEquals(anonymous, anonymous);
		Assertions.assertEquals(anonymous.hashCode(), anonymous.hashCode());
		Assertions.assertNotEquals(anonymous, new XSDReader.XSDType(null, null, Map.of()));
		Assertions.assertNotEquals(anonymous, named);
	}
}
