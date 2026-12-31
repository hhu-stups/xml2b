package de.hhu.stups.xml2b;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.hhu.stups.xml2b.cli.XML2BCli;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Exit codes, messages and created files of the command line interface (without ProB).
 */
public class CliTest {

	private static final int OK = 0, INVALID_INPUT = 1, ERROR = 2;
	private static final String XSD = """
			<xs:schema xmlns:xs="http://www.w3.org/2001/XMLSchema">
			  <xs:element name="r"><xs:complexType><xs:attribute name="n" type="xs:int"/></xs:complexType></xs:element>
			</xs:schema>""";

	@TempDir
	Path tmp;

	private final Logger logger = (Logger) LoggerFactory.getLogger(XML2BCli.class);
	private final ListAppender<ILoggingEvent> log = new ListAppender<>();
	private Path xml, mch, probdata;

	@BeforeEach
	void setUp() throws IOException {
		log.start();
		logger.addAppender(log);
		xml = write("data.xml", "<r n=\"1\"/>");
		mch = tmp.resolve("data.mch");
		probdata = tmp.resolve("data.probdata");
	}

	@AfterEach
	void tearDown() {
		logger.detachAppender(log);
	}

	private Path write(String name, String content) throws IOException {
		return Files.writeString(tmp.resolve(name), content);
	}

	private static int run(Object... args) {
		return XML2BCli.run(List.of(args).stream().map(Object::toString).toArray(String[]::new));
	}

	private void assertLogged(Level level, String text) {
		Assertions.assertTrue(log.list.stream().anyMatch(e -> e.getLevel() == level && e.getFormattedMessage().contains(text)),
				() -> "expected " + level + " message with '" + text + "' in " + log.list);
	}

	@Test
	void testDefaultOutputIsNextToXmlFile() {
		Assertions.assertEquals(OK, run(xml));
		Assertions.assertTrue(Files.exists(mch));
		Assertions.assertTrue(Files.exists(probdata));
		assertLogged(Level.INFO, "translation of data.xml succeeded");
	}

	@Test
	void testInlineDataCreatesNoDataFile() throws Exception {
		Assertions.assertEquals(OK, run(xml, "-inline-data"));
		Assertions.assertTrue(Files.readString(mch).contains("XmlReal(1.0)"));
		Assertions.assertFalse(Files.exists(probdata));
	}

	@Test
	void testAbstractConstantsAreOptional() throws Exception {
		Assertions.assertEquals(OK, run(xml));
		Assertions.assertFalse(Files.readString(mch).contains("ABSTRACT_CONSTANTS"));
		Assertions.assertEquals(OK, run(xml, "-ac"));
		Assertions.assertTrue(Files.readString(mch).contains("ABSTRACT_CONSTANTS"));
	}

	@Test
	void testUpdateDoesNotTouchMachine() throws Exception {
		Files.writeString(mch, "edited by user");
		Files.writeString(probdata, "old");
		Assertions.assertEquals(OK, run(xml, "-update"));
		Assertions.assertEquals("edited by user", Files.readString(mch));
		Assertions.assertNotEquals("old", Files.readString(probdata));
		assertLogged(Level.INFO, "machine file NOT generated");
	}

	@Test
	void testUpdateIsIgnoredForInlinedData() throws Exception {
		Files.writeString(mch, "old");
		Assertions.assertEquals(OK, run(xml, "-update", "-inline-data"));
		Assertions.assertNotEquals("old", Files.readString(mch)); // the data is part of the machine
	}

	@Test
	void testVersion() {
		Assertions.assertEquals(OK, run("-version"));
		assertLogged(Level.INFO, XML2B.getVersion());
		Assertions.assertFalse(Files.exists(mch));
		// the version can also be printed in addition to a translation
		Assertions.assertEquals(OK, run("-version", xml));
		Assertions.assertTrue(Files.exists(mch));
	}

	@Test
	void testInvalidArguments() {
		Assertions.assertEquals(ERROR, run());
		assertLogged(Level.ERROR, "expected an XML file");
		Assertions.assertEquals(ERROR, run(xml, "second.xml"));
		Assertions.assertEquals(ERROR, run(xml, "-unknown"));
		Assertions.assertEquals(ERROR, run(xml, "-o")); // missing value
		Assertions.assertEquals(ERROR, run(xml, "-o", tmp.resolve("out.txt")));
		assertLogged(Level.ERROR, "invalid output location");
		Assertions.assertEquals(ERROR, run(xml, "-frw", "yap"));
		assertLogged(Level.ERROR, "Unsupported Prolog system: yap");
		Assertions.assertFalse(Files.exists(mch));
	}

	@Test
	void testSchemaValidation() throws Exception {
		Path xsd = write("schema.xsd", XSD);
		Assertions.assertEquals(OK, run(xml, "-xsd", xsd));
		assertLogged(Level.INFO, "data.xml is valid according to schema.xsd");

		Path invalid = write("invalid.xml", "<r\n n=\"x\"/>");
		Assertions.assertEquals(INVALID_INPUT, run(invalid, "-xsd", xsd));
		assertLogged(Level.ERROR, "invalid.xml is NOT valid according to schema.xsd");
		assertLogged(Level.ERROR, "cvc-datatype-valid"); // rest of the message depends on the locale
		Assertions.assertFalse(Files.exists(tmp.resolve("invalid.mch")));
	}

	@Test
	void testUnreadableInput() throws Exception {
		Assertions.assertEquals(INVALID_INPUT, run(write("malformed.xml", "<a><b></a>")));
		Assertions.assertEquals(INVALID_INPUT, run(tmp.resolve("missing.xml")));
	}

	@Test
	void testFailingTranslation() throws Exception {
		Path xsd = write("float.xsd", XSD.replace("xs:int", "xs:float"));
		Path infinite = write("infinite.xml", "<r n=\"INF\"/>");
		Assertions.assertEquals(ERROR, run(infinite, "-xsd", xsd));
		assertLogged(Level.ERROR, "translation of infinite.xml failed: number value 'INF' cannot be represented in B");
		Assertions.assertFalse(Files.exists(tmp.resolve("infinite.mch")));

		Assertions.assertEquals(ERROR, run(xml, "-o", tmp.resolve("missing/out.mch"))); // directory does not exist
	}

	@Test
	void testMainReturnsNormallyOnSuccess() {
		XML2BCli.main(new String[]{xml.toString()}); // System.exit would abort the test
		Assertions.assertTrue(Files.exists(mch));
	}

	@Test
	void testExitCodeOfProcess() throws Exception {
		Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
				"-cp", System.getProperty("java.class.path"), XML2BCli.class.getName(), tmp.resolve("missing.xml").toString())
				.redirectErrorStream(true)
				.redirectOutput(tmp.resolve("process.log").toFile())
				.start();
		Assertions.assertTrue(process.waitFor(60, TimeUnit.SECONDS));
		Assertions.assertEquals(INVALID_INPUT, process.exitValue());
	}
}
