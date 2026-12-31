package de.hhu.stups.xml2b;

import de.be4.classicalb.core.parser.BParser;
import de.be4.classicalb.core.parser.node.*;
import de.be4.classicalb.core.parser.util.PrettyPrinter;
import de.be4.classicalb.core.parser.util.Utils;
import de.prob.animator.domainobjects.FormulaExpand;
import de.prob.scripting.Api;
import de.prob.statespace.StateSpace;
import de.prob.statespace.Transition;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xmlunit.assertj3.XmlAssert;
import org.xmlunit.diff.Comparison;
import org.xmlunit.diff.ComparisonResult;
import org.xmlunit.diff.ComparisonType;
import org.xmlunit.diff.DifferenceEvaluators;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.validation.SchemaFactory;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static de.hhu.stups.xml2b.translation.Translator.*;

/**
 * Roundtrip XML -> B -> XML' -> B': XML' is built only from the value of XML_DATA in ProB.
 * XML' must be equal to XML (except for the notation of converted values), and B' must be equal to B (except for the source locations).
 */
public class RoundtripTest {

	@TempDir
	Path tmp;

	// not included: xsd/extension/items.xml - namespaces of attributes and xsi:type are not part of the B data,
	// so the reconstructed XML is not valid w.r.t. the schema anymore
	@ParameterizedTest
	@CsvSource({
			"simple/durations.xml,", "simple/empty.dot.xml,", "simple/large_number.xml,", "simple/simple.xml,", "simple/text_content.xml,",
			"xsd/basic/booleans.xml, xsd/basic/booleans.xsd", "xsd/device.xml, xsd/device.xsd", "xsd/enum_dot.xml, xsd/enum_dot.xsd",
			"xsd/library.xml, xsd/library.xsd", "xsd/ns_data.xml, xsd/ns_person.xsd", "xsd/person.xml, xsd/person.xsd",
			"xsd/settings.xml, xsd/settings.xsd", "xsd/status.xml, xsd/status.xsd", "xsd/ticket.xml, xsd/ticket.xsd"
	})
	void testRoundtrip(String xml, String xsd) throws Exception {
		File original = new File("src/test/resources", xml);
		File schema = xsd == null ? null : new File("src/test/resources", xsd);
		File roundtrip = tmp.resolve("roundtrip.xml").toFile();

		String data = evaluateData(original, schema);
		Document document = toDocument(data);
		TransformerFactory.newInstance().newTransformer().transform(new DOMSource(document), new StreamResult(roundtrip));

		assertSameXml(parse(original, schema), document);
		Assertions.assertEquals(withoutLocations(data), withoutLocations(evaluateData(roundtrip, schema)));
	}

	private String evaluateData(File xml, File xsd) throws Exception {
		XML2BOptions options = XML2BOptions.defaultOptions(xml).withInlineData(true).withOutputFile(tmp.resolve("data.mch").toFile());
		Path machine = new XML2B(xml, xsd, options).generateMachine();
		StateSpace stateSpace = TestModule.getInjector().getInstance(Api.class).b_load(machine.toString());
		try {
			stateSpace.changePreferences(Map.of("PP_SEQUENCES", "TRUE"));
			return stateSpace.getRoot().perform(Transition.SETUP_CONSTANTS_NAME).eval(XML_DATA_NAME, FormulaExpand.EXPAND).toString();
		} finally {
			stateSpace.kill();
		}
	}

	private static String withoutLocations(String data) {
		String result = data.replaceAll(LOCATION_NAME + ":\\([\\d↦()]*\\)", "");
		Assertions.assertNotEquals(data, result);
		return result;
	}

	// ---------- B -> XML ----------

	private static Document toDocument(String data) throws Exception {
		Document document = DocumentBuilderFactory.newInstance().newDocumentBuilder().newDocument();
		List<Node> nodes = new ArrayList<>(List.of(document)); // index = recId, 0 = parent of the root element
		PExpression sequence = ((AExpressionParseUnit) new BParser().parseExpression(data).getPParseUnit()).getExpression();
		for (PExpression rec : items(sequence)) {
			Map<String, PExpression> fields = new HashMap<>();
			for (PRecEntry entry : ((ARecExpression) rec).getEntries()) {
				fields.put(((ARecEntry) entry).getIdentifier().getText(), ((ARecEntry) entry).getValue());
			}
			String namespace = toText(fields.get(NAMESPACE_NAME));
			Element element = document.createElementNS(namespace.isEmpty() ? null : namespace, toText(fields.get(ELEMENT_NAME)));
			for (PExpression attribute : items(fields.get(ATTRIBUTES_NAME))) {
				List<PExpression> pair = ((ACoupleExpression) attribute).getList();
				element.setAttribute(toText(pair.get(0)), toText(pair.get(1)));
			}
			for (PExpression content : items(fields.get(CONTENT_NAME))) {
				element.appendChild(document.createTextNode(toText(content)));
			}
			List<PExpression> parents = items(fields.get(P_IDS_NAME));
			nodes.get(Integer.parseInt(toText(parents.get(parents.size() - 1)))).appendChild(element);
			nodes.add(element);
		}
		return document;
	}

	/** Elements of a set or sequence. */
	private static List<PExpression> items(PExpression value) {
		if (value instanceof ASetExtensionExpression set) {
			return set.getExpressions();
		} else if (value instanceof ASequenceExtensionExpression sequence) {
			return sequence.getExpression();
		}
		Assertions.assertTrue(value instanceof AEmptySetExpression || value instanceof AEmptySequenceExpression, value.toString());
		return List.of();
	}

	private static String toText(PExpression value) {
		if (value instanceof AStringExpression string) {
			return string.getContent().getText();
		} else if (value instanceof ABooleanTrueExpression || value instanceof ABooleanFalseExpression) {
			return String.valueOf(value instanceof ABooleanTrueExpression);
		} else if (value instanceof AFunctionExpression constructor) { // XmlType(v)
			String type = toText(constructor.getIdentifier()).substring("Xml".length());
			PExpression arg = constructor.getParameters().get(0);
			// elements of enumerated sets: Type_value, dots are replaced by ~
			return arg instanceof AIdentifierExpression ? toText(arg).substring(type.length() + 1).replace('~', '.') : toText(arg);
		} else if (value instanceof AIdentifierExpression identifier) {
			return Utils.getAIdentifierAsString(identifier);
		}
		return PrettyPrinter.getPrettyPrint(value); // numbers
	}

	// ---------- comparison of XML and XML' ----------

	private static void assertSameXml(Document expected, Document actual) {
		XmlAssert.assertThat(actual).and(expected)
				.ignoreComments()
				.normalizeWhitespace()
				.withDifferenceEvaluator(DifferenceEvaluators.chain(DifferenceEvaluators.Default, RoundtripTest::allowConvertedValues))
				.areSimilar();
	}

	/** Numbers, durations and booleans have a different notation in B, e.g. PT30S = 3.0E+04. */
	private static ComparisonResult allowConvertedValues(Comparison comparison, ComparisonResult outcome) {
		boolean converted = comparison.getType() == ComparisonType.ATTR_VALUE
				&& comparison.getTestDetails().getValue().toString().matches("true|false|[-+.E\\d]+");
		return converted ? ComparisonResult.SIMILAR : outcome;
	}

	/** Parse with default/fixed values of the schema, text of mixed content is moved before the child elements (as in B). */
	private static Document parse(File xml, File xsd) throws Exception {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setNamespaceAware(true);
		factory.setCoalescing(true); // CDATA as text
		if (xsd != null) {
			factory.setSchema(SchemaFactory.newDefaultInstance().newSchema(xsd));
		}
		Document document = factory.newDocumentBuilder().parse(xml);
		NodeList elements = document.getDocumentElement().getElementsByTagName("*");
		IntStream.range(0, elements.getLength()).mapToObj(elements::item).toList()
				.forEach(element -> element.getParentNode().appendChild(element));
		document.normalize();
		return document;
	}
}
