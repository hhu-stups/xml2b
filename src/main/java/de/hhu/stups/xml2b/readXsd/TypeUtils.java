package de.hhu.stups.xml2b.readXsd;

import com.sun.xml.xsom.XSContentType;
import com.sun.xml.xsom.XSDeclaration;
import com.sun.xml.xsom.XSSimpleType;
import com.sun.xml.xsom.XSType;
import de.be4.classicalb.core.parser.node.PExpression;
import de.be4.classicalb.core.parser.util.ASTBuilder;
import de.hhu.stups.xml2b.bTypes.*;

import javax.xml.XMLConstants;
import javax.xml.namespace.QName;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;

public class TypeUtils {

	private static final Map<String, String> xsdTypesToJava = new HashMap<>();
	// source of mapping:
	//   https://github.com/xmlet/XsdParser
	//   https://www.w3schools.com/XML/schema_elements_ref.asp
	static {
		String string = "String";
		String localDateTime = "LocalDateTime";
		String duration = "Duration";
		String bigInteger = "BigInteger";
		String integer = "Integer";
		String shortString = "Short";
		String qName = "QName";
		String longString = "Long";
		String byteString = "Byte";

		// String types
		xsdTypesToJava.put("xsd:ENTITIES", string);
		xsdTypesToJava.put("xs:ENTITIES", string);
		xsdTypesToJava.put("ENTITIES", string);
		xsdTypesToJava.put("xsd:ENTITY", string);
		xsdTypesToJava.put("xs:ENTITY", string);
		xsdTypesToJava.put("ENTITY", string);
		xsdTypesToJava.put("xsd:ID", string);
		xsdTypesToJava.put("xs:ID", string);
		xsdTypesToJava.put("ID", string);
		xsdTypesToJava.put("xsd:IDREF", string);
		xsdTypesToJava.put("xs:IDREF", string);
		xsdTypesToJava.put("IDREF", string);
		xsdTypesToJava.put("xsd:IDREFS", string);
		xsdTypesToJava.put("xs:IDREFS", string);
		xsdTypesToJava.put("IDREFS", string);
		xsdTypesToJava.put("xsd:language", string);
		xsdTypesToJava.put("xs:language", string);
		xsdTypesToJava.put("language", string);
		xsdTypesToJava.put("xsd:Name", string);
		xsdTypesToJava.put("xs:Name", string);
		xsdTypesToJava.put("Name", string);
		xsdTypesToJava.put("xsd:NCName", string);
		xsdTypesToJava.put("xs:NCName", string);
		xsdTypesToJava.put("NCName", string);
		xsdTypesToJava.put("xsd:NMTOKEN", string);
		xsdTypesToJava.put("xs:NMTOKEN", string);
		xsdTypesToJava.put("NMTOKEN", string);
		xsdTypesToJava.put("xsd:NMTOKENS", string);
		xsdTypesToJava.put("xs:NMTOKENS", string);
		xsdTypesToJava.put("NMTOKENS", string);
		xsdTypesToJava.put("xsd:normalizedString", string);
		xsdTypesToJava.put("xs:normalizedString", string);
		xsdTypesToJava.put("normalizedString", string);
		xsdTypesToJava.put("xsd:string", string);
		xsdTypesToJava.put("xs:string", string);
		xsdTypesToJava.put("string", string);
		xsdTypesToJava.put("xsd:token", string);
		xsdTypesToJava.put("xs:token", string);
		xsdTypesToJava.put("token", string);

		// Date and time types
		xsdTypesToJava.put("xsd:date", localDateTime);
		xsdTypesToJava.put("xs:date", localDateTime);
		xsdTypesToJava.put("date", localDateTime);
		xsdTypesToJava.put("xsd:dateTime", localDateTime);
		xsdTypesToJava.put("xs:dateTime", localDateTime);
		xsdTypesToJava.put("dateTime", localDateTime);
		xsdTypesToJava.put("xsd:localDateTime", localDateTime);
		xsdTypesToJava.put("xs:localDateTime", localDateTime);
		xsdTypesToJava.put("localDateTime", localDateTime);
		xsdTypesToJava.put("xsd:duration", duration);
		xsdTypesToJava.put("xs:duration", duration);
		xsdTypesToJava.put("duration", duration);
		xsdTypesToJava.put("xsd:dayTimeDuration", duration);
		xsdTypesToJava.put("xs:dayTimeDuration", duration);
		xsdTypesToJava.put("dayTimeDuration", duration);
		xsdTypesToJava.put("xsd:yearMonthDuration", string);
		xsdTypesToJava.put("xs:yearMonthDuration", string);
		xsdTypesToJava.put("yearMonthDuration", string);
		xsdTypesToJava.put("xsd:gDay", localDateTime);
		xsdTypesToJava.put("xs:gDay", localDateTime);
		xsdTypesToJava.put("gDay", localDateTime);
		xsdTypesToJava.put("xsd:gMonth", localDateTime);
		xsdTypesToJava.put("xs:gMonth", localDateTime);
		xsdTypesToJava.put("gMonth", localDateTime);
		xsdTypesToJava.put("xsd:gMonthDay", localDateTime);
		xsdTypesToJava.put("xs:gMonthDay", localDateTime);
		xsdTypesToJava.put("gMonthDay", localDateTime);
		xsdTypesToJava.put("xsd:gYear", localDateTime);
		xsdTypesToJava.put("xs:gYear", localDateTime);
		xsdTypesToJava.put("gYear", localDateTime);
		xsdTypesToJava.put("xsd:gYearMonth", localDateTime);
		xsdTypesToJava.put("xs:gYearMonth", localDateTime);
		xsdTypesToJava.put("gYearMonth", localDateTime);
		xsdTypesToJava.put("xsd:time", localDateTime);
		xsdTypesToJava.put("xs:time", localDateTime);
		xsdTypesToJava.put("time", localDateTime);

		// Numeric types
		xsdTypesToJava.put("xsd:byte", byteString);
		xsdTypesToJava.put("xs:byte", byteString);
		xsdTypesToJava.put("byte", byteString);
		xsdTypesToJava.put("xsd:decimal", "BigDecimal");
		xsdTypesToJava.put("xs:decimal", "BigDecimal");
		xsdTypesToJava.put("decimal", "BigDecimal");
		xsdTypesToJava.put("xsd:int", integer);
		xsdTypesToJava.put("xs:int", integer);
		xsdTypesToJava.put("int", integer);
		xsdTypesToJava.put("xsd:integer", bigInteger);
		xsdTypesToJava.put("xs:integer", bigInteger);
		xsdTypesToJava.put("integer", bigInteger);
		xsdTypesToJava.put("xsd:long", longString);
		xsdTypesToJava.put("xs:long", longString);
		xsdTypesToJava.put("long", longString);
		xsdTypesToJava.put("xsd:negativeInteger", bigInteger);
		xsdTypesToJava.put("xs:negativeInteger", bigInteger);
		xsdTypesToJava.put("negativeInteger", bigInteger);
		xsdTypesToJava.put("xsd:nonNegativeInteger", bigInteger);
		xsdTypesToJava.put("xs:nonNegativeInteger", bigInteger);
		xsdTypesToJava.put("nonNegativeInteger", bigInteger);
		xsdTypesToJava.put("xsd:nonPositiveInteger", bigInteger);
		xsdTypesToJava.put("xs:nonPositiveInteger", bigInteger);
		xsdTypesToJava.put("nonPositiveInteger", bigInteger);
		xsdTypesToJava.put("xsd:positiveInteger", bigInteger);
		xsdTypesToJava.put("xs:positiveInteger", bigInteger);
		xsdTypesToJava.put("positiveInteger", bigInteger);
		xsdTypesToJava.put("xsd:short", shortString);
		xsdTypesToJava.put("xs:short", shortString);
		xsdTypesToJava.put("short", shortString);
		xsdTypesToJava.put("xsd:unsignedLong", bigInteger);
		xsdTypesToJava.put("xs:unsignedLong", bigInteger);
		xsdTypesToJava.put("unsignedLong", bigInteger);
		xsdTypesToJava.put("xsd:unsignedInt", longString);
		xsdTypesToJava.put("xs:unsignedInt", longString);
		xsdTypesToJava.put("unsignedInt", longString);
		xsdTypesToJava.put("xsd:unsignedShort", integer);
		xsdTypesToJava.put("xs:unsignedShort", integer);
		xsdTypesToJava.put("unsignedShort", integer);
		xsdTypesToJava.put("xsd:unsignedByte", shortString);
		xsdTypesToJava.put("xs:unsignedByte", shortString);
		xsdTypesToJava.put("unsignedByte", shortString);

		// Misc. types
		xsdTypesToJava.put("xsd:anyURI", string);
		xsdTypesToJava.put("xs:anyURI", string);
		xsdTypesToJava.put("anyURI", string);
		xsdTypesToJava.put("xsd:base64Binary", string);
		xsdTypesToJava.put("xs:base64Binary", string);
		xsdTypesToJava.put("base64Binary", string);
		xsdTypesToJava.put("xsd:boolean", "Boolean");
		xsdTypesToJava.put("xs:boolean", "Boolean");
		xsdTypesToJava.put("boolean", "Boolean");
		xsdTypesToJava.put("xsd:double", "Double");
		xsdTypesToJava.put("xs:double", "Double");
		xsdTypesToJava.put("double", "Double");
		xsdTypesToJava.put("xsd:float", "Float");
		xsdTypesToJava.put("xs:float", "Float");
		xsdTypesToJava.put("float", "Float");
		xsdTypesToJava.put("xsd:hexBinary", string);
		xsdTypesToJava.put("xs:hexBinary", string);
		xsdTypesToJava.put("hexBinary", string);
		xsdTypesToJava.put("xsd:NOTATION", qName);
		xsdTypesToJava.put("xs:NOTATION", qName);
		xsdTypesToJava.put("NOTATION", qName);
		xsdTypesToJava.put("xsd:QName", qName);
		xsdTypesToJava.put("xs:QName", qName);
		xsdTypesToJava.put("QName", qName);
		xsdTypesToJava.put("xsd:untypedAtomic", string);
		xsdTypesToJava.put("xs:untypedAtomic", string);
		xsdTypesToJava.put("untypedAtomic", string);
	}

	public static BAttributeType getBAttributeType(XSType xsdType, String attributeName) {
		return switch (getJavaType(xsdType)) {
			case "BigDecimal", "Double" -> new BRealAttributeType(attributeName);
			case "Float" -> new BFloatAttributeType(attributeName);
			case "BigInteger", "Integer", "Short", "Long", "Byte" -> new BIntegerAttributeType(attributeName);
			case "Duration" -> new BRealAttributeType(attributeName, true);
			case "Boolean" -> new BBoolAttributeType(attributeName);
			default -> new BStringAttributeType(attributeName);
		};
	}

	public static String getJavaType(XSType xsType) {
		XSType type = xsType;
		while (type != null) {
			if (type.getName() != null && XMLConstants.W3C_XML_SCHEMA_NS_URI.equals(type.getTargetNamespace())) {
				// get XSD basic type
				// TODO: check if getQNameAsStringFromDeclaration is really necessary
				return xsdTypesToJava.getOrDefault(getQNameAsStringFromDeclaration(type), "String");
			}
			type = getBaseType(type);
		}
		return "String";
	}

	private static XSType getBaseType(XSType type) {
		if (type.isSimpleType()) {
			return type.asSimpleType().getBaseType();
		} else if (type.isComplexType()) {
			XSContentType contentType = type.asComplexType().getContentType();
			return contentType.asSimpleType();
		}
		return null;
	}

	public static String qNameToString(QName qName) {
		String xsdType = "";
		if (qName != null) {
			if (!qName.getPrefix().isEmpty()) {
				xsdType += qName.getPrefix() + ":";
			}
			xsdType += qName.getLocalPart();
		}
		return xsdType;
	}

	public static QName getQNameFromDeclaration(XSDeclaration xsDeclaration) {
		if (xsDeclaration.getName() == null) {
			return null;
		}
		return new QName(xsDeclaration.getTargetNamespace(), xsDeclaration.getName());
	}

	public static String getQNameAsStringFromDeclaration(XSDeclaration xsDeclaration) {
		return qNameToString(getQNameFromDeclaration(xsDeclaration));
	}

	public static BAttributeType inferAttributeType(String attributeName, String attributeValue) {
		try {
			Duration.parse(attributeValue);
			return new BRealAttributeType(attributeName, true);
		} catch (DateTimeParseException dtpe) {
			if (isRepresentableAsReal(attributeValue.trim())) {
				return new BRealAttributeType(attributeName);
			} else if (attributeValue.equals("true") || attributeValue.equals("false")) {
				return new BBoolAttributeType(attributeName);
			}
		}
		return new BStringAttributeType(attributeName);
	}

	/**
	 * Integers must not be rounded and leading zeros must not be lost: every digit of an ID or a bitmask matters.
	 */
	private static boolean isRepresentableAsReal(String value) {
		try {
			BigDecimal number = new BigDecimal(value); // in contrast to Double: no Java literals like 12f, 1d or 0x1p3
			double real = Double.parseDouble(value);
			boolean isInteger = number.scale() == 0;
			return Double.isFinite(real) && !hasLeadingZeros(value)
					&& (!isInteger || new BigDecimal(real).compareTo(number) == 0);
		} catch (NumberFormatException e) {
			return false;
		}
	}

	private static boolean hasLeadingZeros(String number) {
		int start = number.startsWith("-") || number.startsWith("+") ? 1 : 0;
		return number.startsWith("0", start) && number.length() > start + 1 && Character.isDigit(number.charAt(start + 1));
	}

	public static QName buildQName(String uri, String localName, String qName) {
		QName qname;
		if (uri.isEmpty() || localName.isEmpty()) {
			if (localName.isEmpty()) {
				qname = new QName(qName);
			} else {
				qname = new QName(localName);
			}
		} else {
			qname = new QName(uri, localName);
		}
		return qname;
	}

	public static PExpression parseFiniteDouble(String candidate) {
		switch (candidate) {
			case "NaN", "INF", "+INF", "-INF" -> throw new UnsupportedOperationException("number value '" + candidate + "' cannot be represented in B");
		}
		double value = Double.parseDouble(candidate);
		if (!Double.isFinite(value)) {
			throw new UnsupportedOperationException("number value '" + value + "' cannot be represented in B");
		}
		return ASTBuilder.createRealExpression(String.valueOf(value));
	}
}
