package de.hhu.stups.xml2b;

import de.hhu.stups.xml2b.bTypes.BAttributeType;
import de.hhu.stups.xml2b.bTypes.BRealAttributeType;
import de.hhu.stups.xml2b.bTypes.BStringAttributeType;
import de.hhu.stups.xml2b.readXml.XMLElement;
import de.hhu.stups.xml2b.readXml.XMLReader;
import de.hhu.stups.xml2b.readXsd.XSDElement;
import de.hhu.stups.xml2b.readXsd.XSDReader;
import de.hhu.stups.xml2b.translation.XSDTranslator;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import javax.xml.namespace.QName;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Schemas extending another schema in a different namespace: ext.xsd imports base.xsd from
 * an online location that does not exist and uses xsi:type extensions and a substitution group.
 */
public class XSDExtensionTest {

	private static final Path PATH = Path.of("src/test/resources/xsd/extension");
	private static final File BASE = PATH.resolve("base.xsd").toFile();
	private static final File EXT = PATH.resolve("ext.xsd").toFile();
	private static final File XML = PATH.resolve("items.xml").toFile();
	private static final List<File> SCHEMAS = List.of(BASE, EXT);
	private static final Map<String, File> LOCAL_SCHEMAS = Map.of("urn:base", BASE);

	private static final QName ITEMS = new QName("urn:base", "items");
	private static final QName ITEM = new QName("urn:base", "item");
	private static final QName PAYLOAD = new QName("urn:ext", "payload");
	private static final QName SLOT = new QName("urn:base", "extension");
	private static final QName INFO = new QName("urn:ext", "info");

	@Test
	void testImportResolvedToLocalSchema() {
		XSDReader reader = new XSDReader(SCHEMAS, LOCAL_SCHEMAS);
		Assertions.assertNotNull(reader.getElements().get(List.of(ITEMS, ITEM)));

		XMLReader xmlReader = new XMLReader();
		Assertions.assertEquals(8, xmlReader.readXML(XML, SCHEMAS, LOCAL_SCHEMAS).size()); // all elements read and validated
		Assertions.assertEquals(List.of(), xmlReader.getErrors());
	}

	@Test
	void testSubstitutionGroup() {
		Map<List<QName>, XSDElement> elements = new XSDReader(SCHEMAS, LOCAL_SCHEMAS).getElements();
		// payload replaces the abstract slot base:extension, which itself cannot occur
		XSDElement payload = elements.get(List.of(ITEMS, ITEM, PAYLOAD));
		Assertions.assertNotNull(payload);
		Assertions.assertTrue(payload.getAttributeTypes().get("value").isRequired());
		Assertions.assertNull(elements.get(List.of(ITEMS, ITEM, SLOT)));
	}

	@Test
	void testDerivedTypes() {
		Map<List<QName>, XSDElement> elements = new XSDReader(SCHEMAS, LOCAL_SCHEMAS).getElements();
		// ext:info is required in ext:ExtendedItem, but only occurs for items of that type
		XSDElement info = elements.get(List.of(ITEMS, ITEM, INFO));
		Assertions.assertNotNull(info);
		Assertions.assertEquals(0, info.getMinOccurs().intValue());
		Assertions.assertFalse(info.occursExactlyOnce());
		// ext:note is declared without a type (xs:anyType)
		Assertions.assertNotNull(elements.get(List.of(ITEMS, ITEM, new QName("urn:ext", "note"))));
		// attributes of direct and indirect subtypes are optional attributes of the declared type
		XSDElement item = elements.get(List.of(ITEMS, ITEM));
		Assertions.assertTrue(item.getAttributeTypes().get("id").isRequired());
		Assertions.assertFalse(item.getAttributeTypes().get("code").isRequired());
		Assertions.assertFalse(item.getAttributeTypes().get("level").isRequired());
	}

	@Test
	void testAttributesInSchemaMode() {
		List<XMLElement> xmlElements = new XMLReader().readXML(XML, SCHEMAS, LOCAL_SCHEMAS);
		// <item id="i2" xsi:type="ext:ExtendedItem" ext:code="7">: like the XSD types, qualified attributes use their
		// local name; xsi:type is no data
		Assertions.assertEquals(Map.of("id", "i2", "code", "7"), xmlElements.get(2).attributes());
		// <ext:info ext:text="hello"/>
		Assertions.assertEquals(Map.of("text", "hello"), xmlElements.get(3).attributes());
	}

	@Test
	void testQualifiedAttributeNamedLikeAttributeWithoutNamespace() throws Exception {
		List<File> schemas = List.of(PATH.resolve("same_names_base.xsd").toFile(), PATH.resolve("same_names.xsd").toFile());
		var translator = new XSDTranslator(PATH.resolve("same_names.xml").toFile(), schemas, Map.of()) {
			List<XMLElement> getXmlElements() {
				return xmlElements;
			}
		};
		List<XMLElement> elements = translator.getXmlElements();
		// ext:length is not the declared attribute length, regardless of whether length is present
		Assertions.assertEquals(Map.of("length", "1.5", "ext:length", "long"), elements.get(1).attributes());
		Assertions.assertEquals(Map.of("ext:length", "short"), elements.get(2).attributes());
		// code is only declared by the extension, ext:length has a default value
		Assertions.assertEquals(Map.of("code", "7", "ext:length", "medium"), elements.get(3).attributes());

		Map<String, BAttributeType> types = elements.get(1).typeInformation().getAttributeTypes();
		Assertions.assertInstanceOf(BRealAttributeType.class, types.get("length"));
		Assertions.assertInstanceOf(BStringAttributeType.class, types.get("ext:length"));
		// both attributes are declared by the type of ext:track
		XSDElement track = new XSDReader(schemas, Map.of()).getElements().get(List.of(new QName("urn:ext", "track")));
		Assertions.assertInstanceOf(BRealAttributeType.class, track.getAttributeTypes().get("length"));
	}
}
