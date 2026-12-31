package de.hhu.stups.xml2b;

import de.prob.animator.domainobjects.FormulaExpand;
import de.prob.scripting.Api;
import de.prob.statespace.State;
import de.prob.statespace.StateSpace;
import de.prob.statespace.Transition;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.UnaryOperator;

/**
 * Generated machines are loaded with ProB and the values are checked with B predicates.
 */
public class EndToEndTest {

	private static Api api;

	@TempDir
	Path tmp;

	@BeforeAll
	static void beforeAll() {
		api = TestModule.getInjector().getInstance(Api.class);
	}

	private File write(String name, String content) throws IOException {
		return Files.writeString(tmp.resolve(name), content).toFile();
	}

	private void check(String xml, String schema, UnaryOperator<XML2BOptions> options, String... predicates) throws Exception {
		File xmlFile = write("data.xml", xml);
		File xsdFile = schema == null ? null
				: write("schema.xsd", "<xs:schema xmlns:xs=\"http://www.w3.org/2001/XMLSchema\">" + schema + "</xs:schema>");
		Path machine = new XML2B(xmlFile, xsdFile, options.apply(XML2BOptions.defaultOptions(xmlFile))).generateMachine();
		StateSpace stateSpace = api.b_load(machine.toString());
		try {
			State constants = stateSpace.getRoot().perform(Transition.SETUP_CONSTANTS_NAME);
			for (String predicate : predicates) {
				Assertions.assertEquals("TRUE", constants.eval(predicate, FormulaExpand.EXPAND).toString(), predicate);
			}
		} finally {
			stateSpace.kill();
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"sicstus", "none", "inline"})
	void testAllTypes(String format) throws Exception {
		check("""
						<r int="-5" real="1.50" float="0.25" bool="1" duration="PT1.5S" string="s" enum="dark.blue" ext="x-1" mixed="4.5"/>""",
				"""
						<xs:simpleType name="Color"><xs:restriction base="xs:string">
						  <xs:enumeration value="red"/><xs:enumeration value="dark.blue"/>
						</xs:restriction></xs:simpleType>
						<xs:simpleType name="Custom"><xs:restriction base="xs:string"><xs:pattern value="x-.*"/></xs:restriction></xs:simpleType>
						<xs:simpleType name="Ext"><xs:union memberTypes="Color Custom"/></xs:simpleType>
						<xs:simpleType name="Mixed"><xs:union memberTypes="Color xs:double"/></xs:simpleType>
						<xs:element name="r"><xs:complexType>
						  <xs:attribute name="int" type="xs:int"/>
						  <xs:attribute name="real" type="xs:decimal"/>
						  <xs:attribute name="float" type="xs:float"/>
						  <xs:attribute name="bool" type="xs:boolean"/>
						  <xs:attribute name="duration" type="xs:duration"/>
						  <xs:attribute name="string" type="xs:string"/>
						  <xs:attribute name="enum" type="Color"/>
						  <xs:attribute name="ext" type="Ext"/>
						  <xs:attribute name="mixed" type="Mixed"/>
						  <xs:attribute name="default" type="Color" default="red"/>
						  <xs:attribute name="absent" type="xs:int"/>
						</xs:complexType></xs:element>""",
				o -> format.equals("inline") ? o.withInlineData(true) : o.withPrologSystem(format),
				"size(XML_DATA) = 1",
				"XML_DATA(1)'attributes(\"int\") = XmlInteger(-5)",
				"XML_DATA(1)'attributes(\"real\") = XmlReal(1.5)",
				"XML_DATA(1)'attributes(\"float\") = XmlFloat(0.25)",
				"XML_DATA(1)'attributes(\"bool\") = XmlBool(TRUE)",
				"XML_DATA(1)'attributes(\"duration\") = XmlReal(1500.0)",
				"XML_DATA(1)'attributes(\"string\") = XmlString(\"s\")",
				"XML_DATA(1)'attributes(\"enum\") = XmlColor(`Color_dark~blue`)",
				"XML_DATA(1)'attributes(\"ext\") = XmlExt(`Ext_x-1`)",
				"XML_DATA(1)'attributes(\"mixed\") = XmlMixed(\"4.5\")",
				"XML_DATA(1)'attributes(\"default\") = XmlColor(Color_red)",
				"\"absent\" /: dom(XML_DATA(1)'attributes)",
				"card(Color) = 2 & card(Ext) = 3"
		);
	}

	@ParameterizedTest
	@ValueSource(strings = {"sicstus", "none", "inline"})
	void testSpecialCharacters(String format) throws Exception {
		check("<r a=\"&quot;q&quot; back\\slash\">line 1\nline 2 äß€ 'x'</r>", null,
				o -> format.equals("inline") ? o.withInlineData(true) : o.withPrologSystem(format),
				"XML_DATA(1)'attributes(\"a\") = XmlString(\"\\\"q\\\" back\\\\slash\")",
				"XML_DATA(1)'content = {XmlString(\"line 1\\nline 2 äß€ 'x'\")}");
	}

	@Test
	void testAbstractConstantsWithoutStrings() throws Exception {
		check("<r a=\"1\"/>", null, o -> o.withGenerateAbstractConstants(true),
				"XML_getElementsOfType(\"r\") = {XML_DATA(1)}",
				"XML_allIdsOfType(\"r\") = {}");
	}

	@Test
	void testAbstractConstants() throws Exception {
		check("""
						<lib id="l">
						  <shelf id="s1"><book id="b1"/><book id="b2"/><note/></shelf>
						  <shelf id="s2"><book/></shelf>
						</lib>""",
				null, o -> o.withGenerateAbstractConstants(true),
				"card(XML_getElementsOfType(\"book\")) = 3",
				"XML_getElementsOfType(\"unknown\") = {}",
				"XML_getElementOfId(\"b2\") = {XML_DATA(4)}",
				"XML_getElementOfId(\"unknown\") = {}",
				// direct children only
				"XML_getChilds(XML_DATA(1)) = {XML_DATA(2), XML_DATA(6)}",
				"XML_getChilds(XML_DATA(3)) = {}",
				"XML_getChildsOfType(XML_DATA(2), \"book\") = {XML_DATA(3), XML_DATA(4)}",
				"XML_getChildsOfType(XML_DATA(1), \"book\") = {}",
				"XML_getIdOfElement(XML_DATA(2)) = {\"s1\"}",
				"XML_getIdOfElement(XML_DATA(5)) = {}",
				"XML_allIdsOfType(\"book\") = {\"b1\", \"b2\"}",
				"XML_allIdsOfType(\"note\") = {}",
				// documented in the README: all descendants of an element
				"{i | i : dom(XML_DATA) & i : XML_DATA(2)'recId+1..XML_DATA(2)'maxCId} = {3, 4, 5}");
	}
}
