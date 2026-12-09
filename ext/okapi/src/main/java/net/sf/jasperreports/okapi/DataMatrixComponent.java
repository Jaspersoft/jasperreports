/*
 * JasperReports - Free Java Reporting Library.
 * Copyright (C) 2001 - 2026 Actian Corporation, a division of HCL Software. All rights reserved.
 * https://www.jaspersoft.com
 *
 * Unless you have purchased a commercial license agreement from Actian,
 * the following license terms apply:
 *
 * This program is part of JasperReports.
 *
 * JasperReports is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * JasperReports is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with JasperReports. If not, see <https://www.gnu.org/licenses/>.
 */
package net.sf.jasperreports.okapi;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;

import net.sf.jasperreports.engine.JRConstants;
import net.sf.jasperreports.engine.JRExpression;
import net.sf.jasperreports.engine.util.JRCloneUtils;


/**
 * Data Matrix (ECC 200) barcode.
 * <p>
 * A message split over several symbols (structured append) is described by the
 * position, total and file ID expressions, evaluated for each symbol.
 * </p>
 *
 * @author Teodor Danciu (teodord@users.sourceforge.net)
 */
@JsonTypeName(DataMatrixComponent.COMPONENT_NAME)
public class DataMatrixComponent extends OkapiSizedComponent
{

	public static final String COMPONENT_NAME = COMPONENT_NAME_PREFIX + "DataMatrix";

	public static final String PROPERTY_FORCE_MODE = "forceMode";
	public static final String PROPERTY_PREFERRED_SIZE = "preferredSize";
	public static final String PROPERTY_DATA_TYPE = "dataType";
	public static final String PROPERTY_ECI_MODE = "eciMode";
	public static final String PROPERTY_READER_INIT = "readerInit";
	public static final String PROPERTY_GS1SEPARATOR_GS = "gs1SeparatorGs";
	public static final String PROPERTY_STRUCTURED_APPEND_POSITION_EXPRESSION = "structuredAppendPositionExpression";
	public static final String PROPERTY_STRUCTURED_APPEND_TOTAL_EXPRESSION = "structuredAppendTotalExpression";
	public static final String PROPERTY_STRUCTURED_APPEND_FILE_ID_EXPRESSION = "structuredAppendFileIdExpression";
	public static final String PROPERTY_STRUCTURED_APPEND_FORCED = "structuredAppendForced";

	private static final long serialVersionUID = JRConstants.SERIAL_VERSION_UID;

	private DataMatrixForceModeEnum forceMode;
	private Integer preferredSize;
	private DataMatrixDataTypeEnum dataType;
	private Integer eciMode;
	private Boolean readerInit;
	private Boolean gs1SeparatorGs;
	private JRExpression structuredAppendPositionExpression;
	private JRExpression structuredAppendTotalExpression;
	private JRExpression structuredAppendFileIdExpression;
	private Boolean structuredAppendForced;

	public DataMatrixComponent()
	{
	}

	/**
	 * The shape of the symbol; when not set, square or rectangular, whichever is smaller.
	 * It has no effect when the size is set.
	 */
	@JacksonXmlProperty(isAttribute = true)
	public DataMatrixForceModeEnum getForceMode()
	{
		return forceMode;
	}

	public void setForceMode(DataMatrixForceModeEnum forceMode)
	{
		Object old = this.forceMode;
		this.forceMode = forceMode;
		getEventSupport().firePropertyChange(PROPERTY_FORCE_MODE,
				old, this.forceMode);
	}

	/**
	 * The symbol size, 1 to 30, as numbered in ISO/IEC 16022: 1 to 24 are the square sizes from
	 * 10 x 10 to 144 x 144, 25 to 30 the rectangular ones from 8 x 18 to 16 x 48. Data that doesn't fit
	 * in this size fails. When not set, the smallest size that holds the data.
	 */
	@JsonInclude(Include.NON_NULL)
	@JacksonXmlProperty(isAttribute = true)
	public Integer getPreferredSize()
	{
		return preferredSize;
	}

	public void setPreferredSize(Integer preferredSize)
	{
		Object old = this.preferredSize;
		this.preferredSize = preferredSize;
		getEventSupport().firePropertyChange(PROPERTY_PREFERRED_SIZE,
				old, this.preferredSize);
	}

	/**
	 * How the content is interpreted; when not set, as plain data, in the character set of {@link #getEciMode()}.
	 */
	@JacksonXmlProperty(isAttribute = true)
	public DataMatrixDataTypeEnum getDataType()
	{
		return dataType;
	}

	public void setDataType(DataMatrixDataTypeEnum dataType)
	{
		Object old = this.dataType;
		this.dataType = dataType;
		getEventSupport().firePropertyChange(PROPERTY_DATA_TYPE,
				old, this.dataType);
	}

	/**
	 * The ECI mode, which names the character set of the content; when not set, Okapi chooses one.
	 */
	@JsonInclude(Include.NON_NULL)
	@JacksonXmlProperty(isAttribute = true)
	public Integer getEciMode()
	{
		return eciMode;
	}

	public void setEciMode(Integer eciMode)
	{
		Object old = this.eciMode;
		this.eciMode = eciMode;
		getEventSupport().firePropertyChange(PROPERTY_ECI_MODE,
				old, this.eciMode);
	}

	/**
	 * Whether the symbol is marked as a reader programming symbol.
	 */
	@JsonInclude(Include.NON_NULL)
	@JacksonXmlProperty(isAttribute = true)
	public Boolean getReaderInit()
	{
		return readerInit;
	}

	public void setReaderInit(Boolean readerInit)
	{
		Object old = this.readerInit;
		this.readerInit = readerInit;
		getEventSupport().firePropertyChange(PROPERTY_READER_INIT,
				old, this.readerInit);
	}

	/**
	 * Whether GS1 data separates its fields with the GS character instead of FNC1.
	 */
	@JsonInclude(Include.NON_NULL)
	@JacksonXmlProperty(isAttribute = true)
	public Boolean getGs1SeparatorGs()
	{
		return gs1SeparatorGs;
	}

	public void setGs1SeparatorGs(Boolean gs1SeparatorGs)
	{
		Object old = this.gs1SeparatorGs;
		this.gs1SeparatorGs = gs1SeparatorGs;
		getEventSupport().firePropertyChange(PROPERTY_GS1SEPARATOR_GS,
				old, this.gs1SeparatorGs);
	}

	/**
	 * The position (1 to 16) of this symbol in a structured append series.
	 */
	public JRExpression getStructuredAppendPositionExpression()
	{
		return structuredAppendPositionExpression;
	}

	public void setStructuredAppendPositionExpression(JRExpression structuredAppendPositionExpression)
	{
		Object old = this.structuredAppendPositionExpression;
		this.structuredAppendPositionExpression = structuredAppendPositionExpression;
		getEventSupport().firePropertyChange(PROPERTY_STRUCTURED_APPEND_POSITION_EXPRESSION,
				old, this.structuredAppendPositionExpression);
	}

	/**
	 * The number of symbols (2 to 16) in a structured append series.
	 */
	public JRExpression getStructuredAppendTotalExpression()
	{
		return structuredAppendTotalExpression;
	}

	public void setStructuredAppendTotalExpression(JRExpression structuredAppendTotalExpression)
	{
		Object old = this.structuredAppendTotalExpression;
		this.structuredAppendTotalExpression = structuredAppendTotalExpression;
		getEventSupport().firePropertyChange(PROPERTY_STRUCTURED_APPEND_TOTAL_EXPRESSION,
				old, this.structuredAppendTotalExpression);
	}

	/**
	 * The file ID (1 to 64516) of a structured append series, the same in every symbol of the series.
	 */
	public JRExpression getStructuredAppendFileIdExpression()
	{
		return structuredAppendFileIdExpression;
	}

	public void setStructuredAppendFileIdExpression(JRExpression structuredAppendFileIdExpression)
	{
		Object old = this.structuredAppendFileIdExpression;
		this.structuredAppendFileIdExpression = structuredAppendFileIdExpression;
		getEventSupport().firePropertyChange(PROPERTY_STRUCTURED_APPEND_FILE_ID_EXPRESSION,
				old, this.structuredAppendFileIdExpression);
	}

	/**
	 * Whether the structured append header is written even for a series of one symbol.
	 */
	@JsonInclude(Include.NON_NULL)
	@JacksonXmlProperty(isAttribute = true)
	public Boolean getStructuredAppendForced()
	{
		return structuredAppendForced;
	}

	public void setStructuredAppendForced(Boolean structuredAppendForced)
	{
		Object old = this.structuredAppendForced;
		this.structuredAppendForced = structuredAppendForced;
		getEventSupport().firePropertyChange(PROPERTY_STRUCTURED_APPEND_FORCED,
				old, this.structuredAppendForced);
	}

	@Override
	public Object clone()
	{
		DataMatrixComponent clone = (DataMatrixComponent) super.clone();
		clone.structuredAppendPositionExpression = JRCloneUtils.nullSafeClone(structuredAppendPositionExpression);
		clone.structuredAppendTotalExpression = JRCloneUtils.nullSafeClone(structuredAppendTotalExpression);
		clone.structuredAppendFileIdExpression = JRCloneUtils.nullSafeClone(structuredAppendFileIdExpression);
		return clone;
	}
}
