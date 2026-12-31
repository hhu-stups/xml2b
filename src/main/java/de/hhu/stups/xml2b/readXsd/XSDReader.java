package de.hhu.stups.xml2b.readXsd;

import com.sun.xml.xsom.*;
import com.sun.xml.xsom.parser.XSOMParser;
import de.hhu.stups.xml2b.bTypes.BAttributeType;
import de.hhu.stups.xml2b.bTypes.BEnumSet;
import de.hhu.stups.xml2b.bTypes.BEnumSetAttributeType;
import de.hhu.stups.xml2b.bTypes.BStringAttributeType;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.namespace.QName;
import javax.xml.parsers.SAXParserFactory;
import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Stack;
import java.util.stream.Stream;

import static com.sun.xml.xsom.XSFacet.FACET_ENUMERATION;
import static com.sun.xml.xsom.XSFacet.FACET_PATTERN;
import static de.hhu.stups.xml2b.readXsd.TypeUtils.*;

public class XSDReader {

	public static class XSDType {

		private final QName qName;
		private final BAttributeType contentType;
		private final Map<String, BAttributeType> attributeTypes;

		public XSDType(QName qName, BAttributeType contentType, Map<String, BAttributeType> attributeTypes) {
			this.qName = qName;
			this.contentType = contentType;
			this.attributeTypes = attributeTypes;
		}

		public XSDElement createXSDElement(final QName qName, final List<QName> parents,
		                                   BigInteger minOccurs, BigInteger maxOccurs, boolean isInChoice) {
			return new XSDElement(qName, parents, contentType, attributeTypes, minOccurs, maxOccurs, isInChoice);
		}

		@Override
		public boolean equals(Object obj) {
			// anonymous types (qName == null) are only equal to themselves
			return this == obj || (obj instanceof XSDType xsdType && this.qName != null && this.qName.equals(xsdType.qName));
		}

		@Override
		public int hashCode() {
			return qName == null ? System.identityHashCode(this) : qName.hashCode();
		}
	}

	private final Stack<QName> openElements = new Stack<>();
	private final Map<XSElementDecl, List<QName>> openElementDecls = new HashMap<>();
	private final Map<List<QName>, XSDElement> elements = new HashMap<>();
	// path of a recursive element (not expanded again) -> path of the enclosing element with the same declaration
	private final Map<List<QName>, List<QName>> recursiveElements = new HashMap<>();
	// path of an element with xs:any -> true if the matching elements are validated, i.e. processContents is not "skip"
	private final Map<List<QName>, Boolean> validatedWildcards = new HashMap<>();
	private final Map<QName, BEnumSet> enumSets = new HashMap<>();
	// B identifier -> XSD type name: types with the same local name in different namespaces get different identifiers
	private final Map<String, QName> enumIdentifiers = new HashMap<>();
	private final XSSchemaSet schemaSet;
	private final Map<XSComplexType, List<XSComplexType>> subtypes = new HashMap<>();

	public XSDReader(final File xsdSchema) {
		this(List.of(xsdSchema), Map.of());
	}

	public XSDReader(final List<File> xsdSchemas, final Map<String, File> localSchemas) {
		XSOMParser parser = new XSOMParser(SAXParserFactory.newInstance());
		// for xs:import, XSOM passes the namespace as public ID (null for xs:include)
		parser.setEntityResolver((namespace, systemId) -> namespace != null && localSchemas.containsKey(namespace)
				? new InputSource(localSchemas.get(namespace).toURI().toString()) : null);
		try {
			for (File xsdSchema : xsdSchemas) {
				parser.parse(xsdSchema);
			}
			this.schemaSet = parser.getResult();
		} catch (SAXException | IOException e) {
			throw new IllegalArgumentException("cannot read XSD files " + xsdSchemas + ": " + e.getMessage(), e);
		}
		if (this.schemaSet == null) {
			throw new IllegalArgumentException("XSD files " + xsdSchemas + " are not a valid schema");
		}
		this.collectEnumSets();

		for (XSSchema schema : schemaSet.getSchemas()) {
			for (XSElementDecl element : schema.getElementDecls().values()) {
				collectElementsFromElement(element, null, null, false);
			}
		}
	}

	public Map<List<QName>, XSDElement> getElements() {
		return elements;
	}

	/**
	 * @param path names of all parents and the element itself
	 * @return declaration of the element, null if there is none
	 */
	public XSDElement getElement(List<QName> path) {
		List<QName> resolved = List.of();
		for (QName name : path) {
			List<QName> parent = recursiveElements.getOrDefault(resolved, resolved);
			resolved = new ArrayList<>(parent);
			resolved.add(name);
			if (!elements.containsKey(resolved)) {
				if (elements.containsKey(parent) && !validatedWildcards.getOrDefault(parent, false)) {
					return null;
				}
				resolved = List.of(name); // allowed by xs:any: use the global element, if there is one
			}
		}
		return elements.get(resolved);
	}

	public boolean isGlobalAttribute(String namespace, String localName) {
		return schemaSet.getAttributeDecl(namespace, localName) != null;
	}

	public Map<QName, BEnumSet> getEnumSets() {
		return enumSets;
	}

	private BAttributeType extractAttributeType(XSType type, String attributeName) {
		QName typeName = getQNameFromDeclaration(type);
		if (enumSets.containsKey(typeName)) {
			return new BEnumSetAttributeType(attributeName, enumSets.get(typeName));
		} else {
			return TypeUtils.getBAttributeType(type, attributeName);
		}
	}

	private BAttributeType extractContentType(XSSimpleType type, XSElementDecl elementDecl) {
		BAttributeType contentType = extractAttributeType(type, null);
		contentType.withDefaultValue(elementDecl.getDefaultValue());
		contentType.withFixedValue(elementDecl.getFixedValue());
		return contentType;
	}

	private void collectEnumSets() {
		// go over all simple types
		for (XSSchema schema : schemaSet.getSchemas()) {
			for (XSSimpleType simpleType : schema.getSimpleTypes().values()) {
				QName typeName = getQNameFromDeclaration(simpleType);
				if (simpleType.isRestriction()) {
					XSRestrictionSimpleType restriction = simpleType.asRestriction();
					BEnumSet enumSet = new BEnumSet(uniqueEnumIdentifier(typeName), new HashSet<>());
					collectEnumValuesFromFacets(restriction.iterateDeclaredFacets(), enumSet);
					if (!enumSet.getEnumValues().isEmpty() && TypeUtils.getJavaType(restriction).equals("String")) {
						if (!enumSets.containsKey(typeName)) {
							enumSets.put(typeName, enumSet);
						} else {
							enumSets.get(typeName).addValues(enumSet.getEnumValues());
						}
					}
				} else if (simpleType.isUnion()) {
					// e.g. <xs:union memberTypes="rail3:tBaliseGroupType rail3:tOtherEnumerationValue"/>
					// create new type containing values of all union types
					XSUnionSimpleType union = simpleType.asUnion();
					BEnumSet enumSet = new BEnumSet(uniqueEnumIdentifier(typeName), new HashSet<>());
					for (int i = 0; i < union.getMemberSize(); i++) {
						collectUnionEnumSets(union.getMember(i), enumSet);
						if (!enumSet.getEnumValues().isEmpty()) { // at least one XmlSchemaEnumerationFacet should have been found
							if (!enumSets.containsKey(typeName)) {
								enumSets.put(typeName, enumSet);
							} else {
								enumSets.get(typeName).addValues(enumSet.getEnumValues());
							}
						}
					}
				}
			}
		}
	}

	private String uniqueEnumIdentifier(QName typeName) {
		String base = qNameToString(typeName);
		String identifier = base;
		for (int i = 2; enumIdentifiers.containsKey(identifier) && !enumIdentifiers.get(identifier).equals(typeName); i++) {
			identifier = base + "_" + i;
		}
		enumIdentifiers.put(identifier, typeName);
		return identifier;
	}

	private void collectUnionEnumSets(XSSimpleType type, BEnumSet enumSet) {
		if (type.isRestriction() && type.isGlobal()) { // isGlobal means !isAnonymous
			XSRestrictionSimpleType restriction = type.asRestriction();
			if (TypeUtils.getJavaType(restriction).equals("String")) {
				// Caution: this implicitly collects the enum values!
				if (collectEnumValuesFromFacets(restriction.iterateDeclaredFacets(), enumSet))
					enumSet.setExtensible(); // TODO: we could allow all strings, not just patterns
			} else { // allow all other types like Integer, Double, Boolean (validity of entry is checked by schema validation)
				enumSet.setAllowBuiltIn();
			}
		} else if (type.isUnion()) {
			XSUnionSimpleType union = type.asUnion();
			for (int i = 0; i < union.getMemberSize(); i++) {
				collectUnionEnumSets(union.getMember(i), enumSet);
			}
		}
	}

	private static boolean collectEnumValuesFromFacets(Iterator<XSFacet> facets, BEnumSet enumSet) {
		boolean extensible = false;
		while (facets.hasNext()) {
			XSFacet facet = facets.next();
			if (facet.getName().equals(FACET_ENUMERATION)) { // defines a list of acceptable values
				// replace all dots as these are not allowed in backquoted ProB identifiers
				String value = facet.getValue().value.replace(".", "~");
				if (enumSet.getEnumValues().contains(value)) {
					throw new UnsupportedOperationException(
							"Incompatible enum values: " + value.replace("~",".") + " <-/-> " + value +
							"\nThis is because dots ('.') in xs:enumeration are NOT supported if the same value exists " +
							"with the escape character ~ instead of a dot.");
				}
				enumSet.addValue(value);
			} else if (facet.getName().equals(FACET_PATTERN)) { // defines the exact sequence of characters that are acceptable
				extensible = true;
			}
			// all other facet types do not introduce new acceptable values, but provide bounds for length, minLength, ...
		}
		return extensible;
	}

	private void collectElementsFromElement(XSElementDecl elementDecl, BigInteger minOccurs, BigInteger maxOccurs,
	                                        boolean isInChoice) {
		// A recursive schema (an element that can contain itself, directly or via a type) would be expanded forever
		this.openElements.push(new QName(elementDecl.getTargetNamespace(),elementDecl.getName()));
		List<QName> path = new ArrayList<>(openElements);
		List<QName> enclosingPath = openElementDecls.putIfAbsent(elementDecl, path);
		boolean recursive = enclosingPath != null;
		if (recursive) {
			recursiveElements.put(path, enclosingPath);
		}
		Map<String, BAttributeType> attributes = new HashMap<>();
		BAttributeType contentType = null;
		XSType type = elementDecl.getType();
		if (type.isComplexType()) {
			XSComplexType complexType = type.asComplexType();
			// Extensions: types derived (directly or indirectly) in another namespace, selected with xsi:type. Their children and attributes are optional for the declared type.
			List<XSComplexType> extensions = getAllSubtypes(complexType)
					.filter(c -> !Objects.equals(c.getTargetNamespace(), complexType.getTargetNamespace()))
					.toList();
			if (!recursive) {
				for (XSComplexType c : getSubtypes(complexType)) {
					// children of a derived type (selected with xsi:type) are optional for the declared type
					collectElementsFromParticle(c.getContentType().asParticle(), false, BigInteger.ZERO, BigInteger.ONE);
					if (c.getExplicitContent() != null)
						collectElementsFromParticle(c.getExplicitContent().asParticle(), false, BigInteger.ZERO, BigInteger.ONE);
				}
				for (XSComplexType c : extensions) {
					if (c.getExplicitContent() != null)
						collectElementsFromParticle(c.getExplicitContent().asParticle(), false, BigInteger.ZERO, BigInteger.ONE);
				}
				collectElementsFromParticle(complexType.getContentType().asParticle());
				if (complexType.getExplicitContent() != null)
					collectElementsFromParticle(complexType.getExplicitContent().asParticle());
			}

			attributes.putAll(collectAttributeTypesFromComplexType(complexType));
			for (XSComplexType c : extensions) {
				collectAttributeTypesFromComplexType(c).forEach((name, attributeType) -> {
					attributeType.withIsRequired(false);
					attributes.putIfAbsent(name, attributeType);
				});
			}
			XSSimpleType simpleContent = complexType.getContentType().asSimpleType();
			if (simpleContent != null) { // <xs:simpleContent>: text content with attributes
				contentType = extractContentType(simpleContent, elementDecl);
			} else if (Stream.concat(Stream.of(complexType), getAllSubtypes(complexType)).anyMatch(XSDReader::allowsText)) {
				contentType = new BStringAttributeType(null); // mixed content has no declared type
			}
		} else if (type.isSimpleType()) {
			contentType = extractContentType(type.asSimpleType(), elementDecl);
		}

		this.openElements.pop();
		this.openElementDecls.remove(elementDecl, path);
		XSDType xsdType = new XSDType(getQNameFromDeclaration(type), contentType, attributes);
		XSDElement xsdElement = xsdType.createXSDElement(new QName(elementDecl.getTargetNamespace(), elementDecl.getName()),
				new ArrayList<>(openElements), minOccurs, maxOccurs, isInChoice);
		this.elements.put(xsdElement.getParentsWithThis(), xsdElement);
	}

	private static boolean allowsText(XSComplexType type) {
		return type.isMixed() || type.getContentType().asSimpleType() != null;
	}

	private Stream<XSComplexType> getAllSubtypes(XSComplexType type) {
		return getSubtypes(type).stream().flatMap(s -> Stream.concat(Stream.of(s), getAllSubtypes(s)));
	}

	private List<XSComplexType> getSubtypes(XSComplexType type) {
		return type == schemaSet.getAnyType() ? List.of() : subtypes.computeIfAbsent(type, XSComplexType::getSubtypes);
	}

	private void collectElementsFromParticle(XSParticle particle) {
		collectElementsFromParticle(particle, false, BigInteger.ONE, BigInteger.ONE);
	}

	/**
	 * @param minOccurs the minimal occurrences of the enclosing model groups, e.g. 0 for children of a derived type
	 * @param maxOccurs the maximal occurrences of the enclosing model groups
	 */
	private void collectElementsFromParticle(XSParticle particle, boolean isInChoice, BigInteger minOccurs, BigInteger maxOccurs) {
		if (particle != null) {
			XSTerm term = particle.getTerm();
			BigInteger effectiveMinOccurs = multiplyOccurs(minOccurs, particle.getMinOccurs());
			BigInteger effectiveMaxOccurs = multiplyOccurs(maxOccurs, particle.getMaxOccurs());
			if (term.isElementDecl()) {
				// the element can be replaced by any member of its substitution group (getSubstitutables() includes the element itself); abstract elements cannot occur in documents
				List<XSElementDecl> substitutables = term.asElementDecl().getSubstitutables().stream()
						.filter(element -> !element.isAbstract())
						.map(element -> (XSElementDecl) element)
						.toList();
				boolean isAlternative = isInChoice || substitutables.size() > 1;
				for (XSElementDecl element : substitutables) {
					collectElementsFromElement(element, effectiveMinOccurs, effectiveMaxOccurs, isAlternative);
				}
			} else if (term.isWildcard()) { // <xs:any>
				validatedWildcards.merge(new ArrayList<>(openElements), term.asWildcard().getMode() != XSWildcard.SKIP, Boolean::logicalAnd);
			} else if (term.isModelGroup()) { // <xs:all>, <xs:choice>, <xs:sequence>
				collectElementsFromModelGroup(term.asModelGroup(), isInChoice, effectiveMinOccurs, effectiveMaxOccurs);
			} else if (term.isModelGroupDecl()) { // <xs:group>
				collectElementsFromModelGroup(term.asModelGroupDecl().getModelGroup(), isInChoice, effectiveMinOccurs, effectiveMaxOccurs);
			}
		}
	}

	private void collectElementsFromModelGroup(XSModelGroup modelGroup, boolean isInChoice, BigInteger minOccurs, BigInteger maxOccurs) {
		for (XSParticle childParticle : modelGroup.getChildren()) {
			collectElementsFromParticle(childParticle, isInChoice || modelGroup.getCompositor().equals(XSModelGroup.Compositor.CHOICE), minOccurs, maxOccurs);
		}
	}

	private static BigInteger multiplyOccurs(BigInteger occurs1, BigInteger occurs2) {
		if (occurs1.signum() == 0 || occurs2.signum() == 0) {
			return BigInteger.ZERO;
		} else if (occurs1.signum() < 0 || occurs2.signum() < 0) {
			return BigInteger.valueOf(XSParticle.UNBOUNDED);
		}
		return occurs1.multiply(occurs2);
	}

	private Map<String,BAttributeType> collectAttributeTypesFromComplexType(XSComplexType complexType) {
		Map<String,BAttributeType> attributes = new HashMap<>();
		if (complexType.getBaseType().isComplexType() && !complexType.getBaseType().asComplexType().equals(complexType))
			// e.g. if xs:extension is used: obtain all attributes of base types
			// for xs:restriction: first collect attributes of base types, then overwrite by the restrictions
			attributes.putAll(collectAttributeTypesFromComplexType(complexType.getBaseType().asComplexType()));

		for (XSAttributeUse use : complexType.getAttributeUses()) {
			XSAttributeDecl decl = use.getDecl();
			String attributeName = getQNameAsStringFromDeclaration(decl);
			BAttributeType attributeType = extractAttributeType(decl.getType(), attributeName);
			attributeType.withDefaultValue(use.getDefaultValue());
			attributeType.withFixedValue(use.getFixedValue());
			attributeType.withIsRequired(use.isRequired());
			attributeType.withNamespace(decl.getTargetNamespace());
			// put local name as key for later combination with read XMLElements; attributes without namespace take precedence
			if (decl.getTargetNamespace().isEmpty() || !attributes.containsKey(decl.getName())) {
				attributes.put(decl.getName(), attributeType);
			}
		}
		return attributes;
	}
}
