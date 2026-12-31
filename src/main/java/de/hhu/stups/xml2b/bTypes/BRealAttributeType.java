package de.hhu.stups.xml2b.bTypes;

import de.be4.classicalb.core.parser.node.ARealSetExpression;
import de.be4.classicalb.core.parser.node.PExpression;
import de.hhu.stups.xml2b.readXsd.TypeUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.format.DateTimeParseException;

public class BRealAttributeType extends BAttributeType {
	private final boolean isDuration;

	public BRealAttributeType(final String attributeName) {
		super(attributeName, "REAL");
		this.isDuration = false;
	}

	public BRealAttributeType(final String attributeName, final boolean isDuration) {
		super(attributeName, "REAL");
		this.isDuration = isDuration;
	}

	@Override
	public String toString() {
		return this.getIdentifier() + "(" + this.getTypeString() + ")";
	}

	@Override
	public PExpression getSetExpression() {
		return new ARealSetExpression();
	}

	@Override
	public PExpression getFunctionExpression(final String data) {
		try {
			return super.getFunctionExpression(data);
		} catch (DateTimeParseException | ArithmeticException e) {
			// duration without fixed length (years, months) or too long for nanoseconds: keep it as string
			return new BStringAttributeType(getAttributeName()).getFunctionExpression(data);
		}
	}

	@Override
	public PExpression getRawExpression(String data) {
		if (isDuration) {
			// default values are provided in canonical notation, e.g. P0Y0M0DT0H0M6S
			Duration duration = Duration.parse(data.replace("P0Y0M", "P"));
			data = BigDecimal.valueOf(duration.toNanos())
					.movePointLeft(6)
					.stripTrailingZeros()
					.toPlainString();
		}
		return TypeUtils.parseFiniteDouble(data);
	}
}
