package de.hhu.stups.xml2b.readXml;

import de.hhu.stups.xml2b.bTypes.BAttributeType;
import de.hhu.stups.xml2b.readXsd.XSDElement;

import javax.xml.namespace.QName;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class XMLElement {
	private final QName elementType;
	private final List<Integer> pIds;
	private final List<QName> pNames;
	private final int maxChildId;
	private final int recId;
	private final Map<String, String> attributes;
	private final Map<QName, String> qualifiedAttributes; // attributes with a namespace -> name used in attributes
	private final String content;
	private final int startLine, startColumn, endLine, endColumn;

	private XSDElement typeInformation = null;

	public XMLElement(QName elementType, List<Integer> pIds, List<QName> pNames, int nrOfChildren, int recId,
	                  Map<String, String> attributes, Map<QName, String> qualifiedAttributes, String content,
	                  int startLine, int startColumn, int endLine, int endColumn) {
		this.elementType = elementType;
		this.pIds = pIds;
		this.pNames = pNames;
		this.maxChildId = recId + nrOfChildren;
		this.recId = recId;
		this.attributes = attributes;
		this.qualifiedAttributes = qualifiedAttributes;
		this.content = content;
		this.startLine = startLine;
		this.startColumn = startColumn;
		this.endLine = endLine;
		this.endColumn = endColumn;
		nameQualifiedAttributes(Map.of());
	}

	/**
	 * Like the XSD types, attributes with a namespace use their local name, e.g. code for ext:code, unless it is the name of another
	 * attribute that is present or declared.
	 */
	public void nameQualifiedAttributes(Map<String, BAttributeType> declaredTypes) {
		Map<QName, String> values = new LinkedHashMap<>();
		qualifiedAttributes.forEach((attribute, name) -> values.put(attribute, attributes.remove(name)));
		values.forEach((attribute, value) -> {
			String name = attribute.getLocalPart();
			BAttributeType declaredType = declaredTypes.get(name);
			if (attributes.containsKey(name) || declaredType != null && !declaredType.getNamespace().equals(attribute.getNamespaceURI())) {
				name = attribute.getPrefix() + ":" + name;
			}
			attributes.put(name, value);
			qualifiedAttributes.put(attribute, name);
		});
	}

	public String getAttributeNamespace(String name) {
		return qualifiedAttributes.entrySet().stream().filter(e -> e.getValue().equals(name))
				.map(e -> e.getKey().getNamespaceURI()).findAny().orElse("");
	}

	public void addTypeInformation(final XSDElement typeInformation) {
		this.typeInformation = typeInformation;
	}

	public QName elementType() {
		return elementType;
	}

	public List<Integer> pIds() {
		return pIds;
	}

	public List<QName> pNames() {
		return pNames;
	}

	public List<QName> pNamesWithThis() {
		List<QName> parentsWithThis = new ArrayList<>(this.pNames);
		parentsWithThis.add(this.elementType);
		return parentsWithThis;
	}

	public int maxCId() {
		return this.maxChildId;
	}

	public int recId() {
		return recId;
	}

	public Map<String, String> attributes() {
		return attributes;
	}

	public String content() {
		return content;
	}

	public XSDElement typeInformation() {
		return this.typeInformation;
	}

	public int startLine() {
		return startLine;
	}

	public int startColumn() {
		return startColumn;
	}

	public int endLine() {
		return endLine;
	}

	public int endColumn() {
		return endColumn;
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj) {
			return true;
		}
		if (obj instanceof XMLElement xmlElement) {
			return elementType.equals(xmlElement.elementType())
					&& pIds.equals(xmlElement.pIds())
					&& recId == xmlElement.recId()
					&& attributes.equals(xmlElement.attributes());
		}
		return false;
	}

	@Override
	public int hashCode() {
		return Objects.hash(elementType, pIds, recId, attributes);
	}

	@Override
	public String toString() {
		return "XMLElement[" +
				"elementType=" + elementType + ", " +
				"pIds=" + pIds + ", " +
				"pNames=" + pNames + ", " +
				"maxCId=" + maxChildId + ", " +
				"recId=" + recId + ", " +
				"attributes=" + attributes + ", " +
				"content=" + content + ", " +
				"(" + startLine + "," + startColumn + ") -> (" + endLine + "," + endColumn + ")]";
	}
}
