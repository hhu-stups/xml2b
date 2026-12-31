package de.hhu.stups.xml2b;

import de.be4.classicalb.core.parser.exceptions.BCompoundException;
import de.be4.classicalb.core.parser.node.Start;
import de.be4.classicalb.core.parser.util.PrettyPrinter;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Translation of complete files to B machines via the Java API (without ProB).
 */
public class TranslatorTest {

	@TempDir
	Path tmp;

	private File write(String name, String content) throws IOException {
		return Files.writeString(tmp.resolve(name), content).toFile();
	}

	private File schema(String content) throws IOException {
		return write("schema.xsd", "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\">" + content + "</xs:schema>");
	}

	private static XML2BOptions inline(File xml) {
		return XML2BOptions.defaultOptions(xml).withInlineData(true);
	}

	/** @return the machine with inlined data */
	private String translate(String xml, String schema) throws Exception {
		File xmlFile = write("data.xml", xml);
		XML2B xml2b = schema == null ? new XML2B(xmlFile, inline(xmlFile)) : new XML2B(xmlFile, schema(schema), inline(xmlFile));
		return PrettyPrinter.getPrettyPrint(xml2b.translate());
	}

	private static void assertContains(String expected, String machine) {
		Assertions.assertTrue(machine.contains(expected), () -> "expected '" + expected + "' in:\n" + machine);
	}

	private static void assertContainsNot(String unexpected, String machine) {
		Assertions.assertFalse(machine.contains(unexpected), () -> "unexpected '" + unexpected + "' in:\n" + machine);
	}

	// ---------- Java API ----------

	@Test
	void testBuildProperties() {
		// placeholders must be replaced by the build
		Assertions.assertTrue(XML2B.getVersion().matches("\\d+\\.\\d+\\.\\d+.*"), XML2B.getVersion());
		Assertions.assertTrue(XML2B.getGitSha().matches("[0-9a-f]{40}"), XML2B.getGitSha());
	}

	@Test
	void testTranslationIsCached() throws Exception {
		File xml = write("data.xml", "<r/>");
		XML2B xml2b = new XML2B(xml, inline(xml));
		Start start = xml2b.translate();
		Assertions.assertSame(start, xml2b.translate());
	}

	@Test
	void testGenerateMachineWithDefaultOptions() throws Exception {
		File xml = write("data.xml", "<r a=\"x\"/>");
		Path machine = new XML2B(xml).generateMachine();
		Assertions.assertEquals(tmp.resolve("data.mch").toAbsolutePath(), machine);
		String content = Files.readString(machine);
		assertContains("MACHINE data", content);
		assertContains("READ_PROB_DATA_FILE(", content);
		assertContains("\"data.probdata\"", content);
		Assertions.assertTrue(Files.size(tmp.resolve("data.probdata")) > 0);
	}

	@Test
	void testGenerateMachineWithUpdateDataOnly() throws Exception {
		File xml = write("data.xml", "<r a=\"x\"/>");
		XML2BOptions options = XML2BOptions.defaultOptions(xml).withUpdateDataOnly(true);
		// the machine is created if it does not exist yet ...
		Path machine = new XML2B(xml, options).generateMachine();
		Assertions.assertTrue(Files.exists(machine));
		// ... but not overwritten
		Files.writeString(machine, "edited by user");
		new XML2B(xml, options).generateMachine();
		Assertions.assertEquals("edited by user", Files.readString(machine));
		new XML2B(xml).generateMachine();
		Assertions.assertNotEquals("edited by user", Files.readString(machine));
	}

	@Test
	void testDataFileFormats() throws Exception {
		File xml = write("data.xml", "<r a=\"some value\"/>");
		Path data = tmp.resolve("data.probdata");
		XML2BOptions options = XML2BOptions.defaultOptions(xml);

		new XML2B(xml, options.withPrologSystem("none")).translate();
		String text = Files.readString(data);
		Assertions.assertTrue(text.contains("some value") && text.strip().endsWith("."), text);

		new XML2B(xml, options.withPrologSystem("sicstus")).translate();
		byte[] sicstus = Files.readAllBytes(data);
		Assertions.assertEquals('D', sicstus[0]); // header of SICStus fast_write

		new XML2B(xml, options.withPrologSystem("swi")).translate();
		byte[] swi = Files.readAllBytes(data);
		Assertions.assertTrue(new String(swi, StandardCharsets.ISO_8859_1).contains("some value"));
		Assertions.assertFalse(Arrays.equals(sicstus, swi));
	}

	@Test
	void testInvalidXmlIsReportedWithLocation() throws Exception {
		File xml = write("data.xml", "<r>\n<n>x</n>\n<n>y</n>\n</r>");
		File xsd = schema("""
				<xs:element name="r"><xs:complexType><xs:sequence>
				  <xs:element name="n" type="xs:int" maxOccurs="unbounded"/>
				</xs:sequence></xs:complexType></xs:element>""");
		BCompoundException e = Assertions.assertThrows(BCompoundException.class, () -> new XML2B(xml, xsd));
		Assertions.assertEquals(2, e.getBExceptions().stream().map(b -> b.getLocations().get(0).getStartLine()).distinct().count());
		Assertions.assertEquals(xml.getAbsolutePath(), e.getBExceptions().get(0).getFilename());
	}

	@Test
	void testUnwritableDataFile() throws Exception {
		File xml = write("data.xml", "<r/>");
		XML2B xml2b = new XML2B(xml, XML2BOptions.defaultOptions(xml).withDirectory(tmp.resolve("missing")));
		RuntimeException e = Assertions.assertThrows(RuntimeException.class, xml2b::translate);
		Assertions.assertInstanceOf(IOException.class, e.getCause());
	}

	// ---------- generated machines ----------

	@Test
	void testEmptyDocumentWithoutSchema() throws Exception {
		String machine = translate("<r/>", null);
		assertContains("XML_ATTRIBUTE_TYPES = XmlString(STRING)", machine); // free type needs a constructor
		assertContains("content: {}, attributes: {}", machine);
		assertContainsNot("SETS", machine);
	}

	@Test
	void testSpecialCharactersAreEscaped() throws Exception {
		assertContains("XmlString(\"a \\\"b\\\" \\\\n\")", translate("<r>a \"b\" \\n</r>", null));
	}

	@Test
	void testDefaultContent() throws Exception {
		String schema = "<xs:element name=\"r\" type=\"xs:int\" default=\"7\"/>";
		assertContains("content: {XmlInteger(7)}", translate("<r/>", schema));
		assertContains("content: {XmlInteger(8)}", translate("<r> 8 </r>", schema));
	}

	@Test
	void testTypesOfAbsentElementsAreDeclared() throws Exception {
		// the free type depends on the schema, not on the data: machines can be reused with other data
		String machine = translate("<r/>", """
				<xs:element name="r"><xs:complexType>
				  <xs:sequence><xs:element name="c" type="xs:boolean" minOccurs="0"/></xs:sequence>
				  <xs:attribute name="a" type="xs:int"/>
				</xs:complexType></xs:element>
				<xs:element name="unused"><xs:complexType><xs:attribute name="b" type="xs:decimal"/></xs:complexType></xs:element>""");
		assertContains("XmlBool(BOOL)", machine);
		assertContains("XmlInteger(INTEGER)", machine);
		assertContains("XmlReal(REAL)", machine);
	}

	@Test
	void testElementsUnknownToSchema() throws Exception {
		// lax wildcard: types of unknown content are inferred like without a schema
		String machine = translate("<r><unknown n=\"2\" b=\"true\" s=\"x\">1.5</unknown></r>", """
				<xs:element name="r"><xs:complexType><xs:sequence>
				  <xs:any processContents="lax" maxOccurs="unbounded"/>
				</xs:sequence></xs:complexType></xs:element>""");
		assertContains("content: {XmlReal(1.5)}", machine);
		assertContains("(\"n\", XmlReal(2.0))", machine);
		assertContains("(\"b\", XmlBool(TRUE))", machine);
		assertContains("(\"s\", XmlString(\"x\"))", machine);
	}

	private static String wildcard(String processContents) {
		return """
				<xs:element name="r"><xs:complexType><xs:sequence>
				  <xs:any processContents="%s" minOccurs="0" maxOccurs="unbounded"/>
				</xs:sequence></xs:complexType></xs:element>
				<xs:element name="known"><xs:complexType>
				  <xs:sequence><xs:element name="child" type="xs:int" minOccurs="0"/></xs:sequence>
				  <xs:attribute name="n" type="xs:int"/>
				  <xs:attribute name="d" type="xs:int" default="7"/>
				</xs:complexType></xs:element>""".formatted(processContents);
	}

	@Test
	void testGlobalElementsInWildcard() throws Exception {
		for (String processContents : new String[]{"strict", "lax"}) {
			String machine = translate("<r><known n=\"2\"><child>3</child></known></r>", wildcard(processContents));
			assertContains("(\"n\", XmlInteger(2))", machine);
			assertContains("(\"d\", XmlInteger(7))", machine);
			assertContains("content: {XmlInteger(3)}", machine);
		}
		// also if nested in an unknown element or in another wildcard
		String machine = translate("<r><unknown n=\"1\"><known n=\"2\"/></unknown><r><known n=\"3\"/></r></r>", wildcard("lax"));
		assertContains("(\"n\", XmlReal(1.0))", machine);
		assertContains("(\"n\", XmlInteger(2))", machine);
		assertContains("(\"n\", XmlInteger(3))", machine);
	}

	@Test
	void testGlobalElementsInSkippedWildcard() throws Exception {
		// not validated: the values do not have to match the declared type
		String machine = translate("<r><known n=\"abc\"><known n=\"def\"/></known></r>", wildcard("skip"));
		assertContains("(\"n\", XmlString(\"abc\"))", machine);
		assertContains("(\"n\", XmlString(\"def\"))", machine);
		assertContainsNot("XmlInteger(7)", machine);
	}

	@Test
	void testAttributesUnknownToSchema() throws Exception {
		String machine = translate("<r><e d=\"1\" n=\"2\"/><e d=\"1\" n=\"x\"/><e d=\"1\"/><e d=\"1\" g=\"7\" xmlns:o=\"urn:o\" o:g=\"8\"/></r>", """
				<xs:attribute name="g" type="xs:string"/>
				<xs:element name="r"><xs:complexType><xs:sequence>
				  <xs:element name="e" maxOccurs="unbounded"><xs:complexType>
				    <xs:attribute name="d" type="xs:string"/>
				    <xs:anyAttribute processContents="lax"/>
				  </xs:complexType></xs:element>
				</xs:sequence></xs:complexType></xs:element>""");
		// inferred for each element, declared types are kept
		assertContains("(\"n\", XmlReal(2.0))", machine);
		assertContains("(\"n\", XmlString(\"x\"))", machine);
		assertContains("(\"d\", XmlString(\"1\"))", machine);
		// global attribute: do not infer a type that contradicts the declaration
		assertContains("(\"g\", XmlString(\"7\"))", machine);
		// same name, but another namespace
		assertContains("(\"o:g\", XmlReal(8.0))", machine);
	}

	@Test
	void testDurationsWithYearsAndMonthsAreStrings() throws Exception {
		String schema = """
				<xs:element name="r"><xs:complexType><xs:sequence>
				  <xs:element name="d" type="xs:duration" maxOccurs="unbounded"/>
				</xs:sequence><xs:attribute name="a" type="xs:duration" default="PT6S"/><xs:attribute name="b" type="xs:duration" default="P1M"/></xs:complexType></xs:element>""";
		String machine = translate("<r><d>PT6S</d><d>P1Y2M</d><d>P200000D</d></r>", schema);
		assertContains("content: {XmlReal(6000.0)}", machine);
		assertContains("content: {XmlString(\"P1Y2M\")}", machine);
		assertContains("content: {XmlString(\"P200000D\")}", machine); // more nanoseconds than a long can represent
		// the parser provides default values in canonical notation
		assertContains("(\"a\", XmlReal(6000.0))", machine);
		assertContains("(\"b\", XmlString(\"P0Y1M0DT0H0M0S\"))", machine);
		assertContains("XmlString(STRING)", machine); // constructor is declared
		// same result without schema
		assertContains("(\"a\", XmlString(\"P1Y\"))", translate("<r a=\"P1Y\"/>", null));
	}

	@Test
	void testExtensibleEnumSetContainsValuesFromData() throws Exception {
		String machine = translate("<r a=\"x-1.0\"/>", """
				<xs:simpleType name="V"><xs:restriction base="xs:string"><xs:enumeration value="known"/></xs:restriction></xs:simpleType>
				<xs:simpleType name="P"><xs:restriction base="xs:string"><xs:pattern value="x-.*"/></xs:restriction></xs:simpleType>
				<xs:simpleType name="E"><xs:union memberTypes="V P"/></xs:simpleType>
				<xs:element name="r"><xs:complexType>
				  <xs:attribute name="a" type="E"/>
				  <xs:attribute name="b" type="E" default="x-default"/>
				</xs:complexType></xs:element>""");
		String set = machine.substring(machine.indexOf(" E = {"), machine.indexOf('}', machine.indexOf(" E = {")));
		for (String value : new String[]{"E_known", "`E_x-1~0`", "`E_x-default`"}) {
			assertContains(value, set);
		}
		assertContains("(\"a\", XmlE(`E_x-1~0`))", machine);
		assertContains("(\"b\", XmlE(`E_x-default`))", machine);
	}

	@Test
	void testNameClashOfEnumSet() {
		RuntimeException e = Assertions.assertThrows(RuntimeException.class, () -> translate("<r a=\"x\"/>", """
				<xs:simpleType name="XML_DATA"><xs:restriction base="xs:string"><xs:enumeration value="x"/></xs:restriction></xs:simpleType>
				<xs:element name="r"><xs:complexType><xs:attribute name="a" type="XML_DATA"/></xs:complexType></xs:element>"""));
		Assertions.assertEquals("Duplicate identifiers found in generated AST: [XML_DATA]", e.getMessage());
	}

	private static String simpleContent(String base) {
		return """
				<xs:simpleType name="Color"><xs:restriction base="xs:string"><xs:enumeration value="red"/></xs:restriction></xs:simpleType>
				<xs:complexType name="Base"><xs:simpleContent><xs:extension base="%s">
				  <xs:attribute name="n" type="xs:int"/>
				</xs:extension></xs:simpleContent></xs:complexType>
				<xs:complexType name="Derived"><xs:simpleContent><xs:extension base="Base">
				  <xs:attribute name="m" type="xs:int"/>
				</xs:extension></xs:simpleContent></xs:complexType>
				""".formatted(base);
	}

	@Test
	void testSimpleContentHasDeclaredType() throws Exception {
		for (String type : new String[]{"Base", "Derived"}) {
			String element = "<xs:element name=\"r\" type=\"" + type + "\"/>";
			assertContains("content: {XmlReal(2.5)}", translate("<r n=\"1\">2.5</r>", simpleContent("xs:decimal") + element));
			assertContains("content: {XmlBool(TRUE)}", translate("<r n=\"1\">1</r>", simpleContent("xs:boolean") + element));
			assertContains("content: {XmlString(\"2.5\")}", translate("<r n=\"1\">2.5</r>", simpleContent("xs:string") + element));
			assertContains("content: {XmlColor(Color_red)}", translate("<r n=\"1\">red</r>", simpleContent("Color") + element));
		}
		String machine = translate("<r>2.5</r>", simpleContent("xs:decimal") + "<xs:element name=\"r\" type=\"Base\"/>");
		assertContains("XmlReal(REAL)", machine);
	}

	@Test
	void testDefaultValueOfSimpleContent() throws Exception {
		String schema = simpleContent("xs:int");
		assertContains("content: {XmlInteger(7)}", translate("<r/>", schema + "<xs:element name=\"r\" type=\"Base\" default=\"7\"/>"));
		assertContains("content: {XmlInteger(8)}", translate("<r/>", schema + "<xs:element name=\"r\" type=\"Base\" fixed=\"8\"/>"));
	}

	@Test
	void testMixedContentWithoutOtherStrings() throws Exception {
		String schema = """
				<xs:element name="r"><xs:complexType mixed="true"><xs:sequence>
				  <xs:element name="n" type="xs:int" minOccurs="0"/>
				</xs:sequence></xs:complexType></xs:element>""";
		assertContains("content: {XmlString(\"text\")}", translate("<r>text<n>1</n></r>", schema));
		// also declared if the current data contains no text, see testTypesOfAbsentElementsAreDeclared
		assertContains("XmlString(STRING)", translate("<r><n>1</n></r>", schema));
	}

	@Test
	void testAbstractConstantsWithoutStrings() throws Exception {
		File xml = write("data.xml", "<r a=\"1\"/>");
		String machine = PrettyPrinter.getPrettyPrint(new XML2B(xml, inline(xml).withGenerateAbstractConstants(true)).translate());
		assertContains("XmlString(STRING)", machine);
	}

	@Test
	void testDeeplyNestedRecursiveElements() throws Exception {
		// two different cycles: sec/sec and sec/box/sec
		String machine = translate("""
				<doc><sec v="1"><box w="2"><sec v="3"><sec v="4"><box w="5"><sec v="6"><t>7</t></sec></box></sec></sec></box></sec></doc>""", """
				<xs:complexType name="Sec">
				  <xs:choice minOccurs="0" maxOccurs="unbounded">
				    <xs:element name="sec" type="Sec"/>
				    <xs:element ref="box"/>
				    <xs:element name="t" type="xs:int"/>
				  </xs:choice>
				  <xs:attribute name="v" type="xs:int"/>
				</xs:complexType>
				<xs:element name="box"><xs:complexType>
				  <xs:sequence><xs:element name="sec" type="Sec"/></xs:sequence>
				  <xs:attribute name="w" type="xs:int"/>
				</xs:complexType></xs:element>
				<xs:element name="doc"><xs:complexType><xs:sequence><xs:element name="sec" type="Sec"/></xs:sequence></xs:complexType></xs:element>""");
		for (int i = 1; i <= 7; i++) {
			assertContains("XmlInteger(" + i + ")", machine);
		}
		assertContainsNot("XmlString(\"", machine);
	}
}
