package de.hhu.stups.xml2b.translation;

import de.be4.classicalb.core.parser.exceptions.BCompoundException;
import de.be4.classicalb.core.parser.node.AEnumeratedSetSet;
import de.be4.classicalb.core.parser.node.PSet;
import de.be4.classicalb.core.parser.util.ASTBuilder;
import de.hhu.stups.xml2b.bTypes.*;
import de.hhu.stups.xml2b.readXml.XMLElement;
import de.hhu.stups.xml2b.readXsd.TypeUtils;
import de.hhu.stups.xml2b.readXsd.XSDElement;

import javax.xml.namespace.QName;
import java.io.File;
import java.util.*;
import java.util.stream.Collectors;

public class XSDTranslator extends Translator {

	public XSDTranslator(final File xmlFile, final File xsdFile) throws BCompoundException {
		super(xmlFile, xsdFile);
	}

	public XSDTranslator(final File xmlFile, final List<File> xsdFiles, final Map<String, File> localSchemas) throws BCompoundException {
		super(xmlFile, xsdFiles, localSchemas);
	}

	@Override
	protected void getTypes() {
		Map<List<QName>, XSDElement> types = xsdReader.getElements();
		Set<List<QName>> notPresentElements = new HashSet<>(types.keySet());
		for (XMLElement xmlElement : xmlElements) {
			XSDElement xsdElement = xsdReader.getElement(xmlElement.pNamesWithThis());
			if (xsdElement != null) {
				xmlElement.nameQualifiedAttributes(xsdElement.getAttributeTypes());
			}
			Set<String> presentAttributes = new HashSet<>(xmlElement.attributes().keySet());
			if (xsdElement != null) {
				// we consider all parent elements here, so the attribute types should be unique
				// thus: same attribute for same xmlElement in same namespace should not be a problem
				Map<String, BAttributeType> attributeTypes = xsdElement.getAttributeTypes();
				attributeTypes.forEach((name, type) -> allAttributeTypes.put(type.getIdentifier(), type));
				presentAttributes.removeAll(attributeTypes.keySet());
				// copy: types of undeclared attributes depend on the values of this element
				xsdElement = new XSDElement(xmlElement.elementType(), xmlElement.pNames(), xsdElement.getContentType(), new HashMap<>(attributeTypes));
			} else {
				// type is not provided by XSD, do standalone translation for this element
				xsdElement = StandaloneTranslator.getXsdElement(xmlElement, new HashMap<>());
			}
			for (String attribute : presentAttributes) {
				// no type is enforced by the schema -- infer it, but do not contradict the declaration of a global attribute
				String localName = attribute.substring(attribute.indexOf(':') + 1);
				BAttributeType bAttributeType = xsdReader.isGlobalAttribute(xmlElement.getAttributeNamespace(attribute), localName)
						? new BStringAttributeType(attribute)
						: TypeUtils.inferAttributeType(attribute, xmlElement.attributes().get(attribute));
				xsdElement.addAttributeType(attribute, bAttributeType);
				allAttributeTypes.put(bAttributeType.getIdentifier(), bAttributeType);
			}
			BAttributeType contentType = xsdElement.getContentType();
			if (contentType != null) {
				allAttributeTypes.put(contentType.getIdentifier(), contentType);
			}
			// IMPORTANT: ensure that for each xmlElement type info is added!
			xmlElement.addTypeInformation(xsdElement);
			notPresentElements.remove(xmlElement.pNamesWithThis());
		}

		for (List<QName> notPresentElement : notPresentElements) {
			XSDElement xsdElement = types.get(notPresentElement);
			xsdElement.getAttributeTypes().forEach((name, type) -> allAttributeTypes.put(type.getIdentifier(), type));
			BAttributeType contentType = xsdElement.getContentType();
			if (contentType != null) {
				allAttributeTypes.put(contentType.getIdentifier(), contentType);
			}
		}
	}

	@Override
	protected List<PSet> getEnumSets(List<String> usedIdentifiers) {
		List<PSet> enumSets = new ArrayList<>();
		for (QName enumSetId : xsdReader.getEnumSets().keySet()) {
			BEnumSet enumSet = xsdReader.getEnumSets().get(enumSetId);
			enumSets.add(new AEnumeratedSetSet(enumSet.getIdentifierExpression().getIdentifier(),
					enumSet.getEnumValues().stream()
							.map(enumSet::getValueIdentifier)
							.map(ASTBuilder::createIdentifier).collect(Collectors.toList())));
			usedIdentifiers.add(enumSet.getIdentifierExpression().toString().trim());
		}
		return enumSets;
	}
}
