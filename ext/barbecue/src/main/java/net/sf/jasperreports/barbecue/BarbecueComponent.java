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
package net.sf.jasperreports.barbecue;

import com.fasterxml.jackson.annotation.JsonGetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.annotation.JsonTypeName;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;

import net.sf.jasperreports.engine.JRCloneable;
import net.sf.jasperreports.engine.JREvaluation;
import net.sf.jasperreports.engine.JRExpression;
import net.sf.jasperreports.engine.component.ContextAwareComponent;
import net.sf.jasperreports.engine.type.RotationEnum;
import net.sf.jasperreports.engine.xml.JRXmlConstants;

/**
 * @author Lucian Chirita (lucianc@users.sourceforge.net)
 */
@JsonPropertyOrder({
	JRXmlConstants.ATTRIBUTE_type,
	"drawText",
	"checksumRequired",
	"barWidth",
	"barHeight",
	JRXmlConstants.ATTRIBUTE_rotation,
	JRXmlConstants.ATTRIBUTE_evaluationTime,
	JRXmlConstants.ATTRIBUTE_evaluationGroup,
	"codeExpression",
	"applicationIdentifierExpression"
	})
@JsonTypeName(BarbecueExtensionsRegistryFactory.BARBECUE_COMPONENT_NAME)
@JsonDeserialize(as = StandardBarbecueComponent.class)
public interface BarbecueComponent extends ContextAwareComponent, JREvaluation, JRCloneable
{
	String METADATA_KEY_QUALIFICATION = 
			BarbecueExtensionsRegistryFactory.BARBECUE_COMPONENT_NAME;
	
	//TODO scale type, alignment

	@JacksonXmlProperty(isAttribute = true)
	String getType();

	JRExpression getApplicationIdentifierExpression();
	
	//TODO use Object?
	JRExpression getCodeExpression();

	@JacksonXmlProperty(isAttribute = true)
	boolean isDrawText();

	@JacksonXmlProperty(isAttribute = true)
	boolean isChecksumRequired();
	
	@JacksonXmlProperty(isAttribute = true)
	Integer getBarWidth();
	
	@JacksonXmlProperty(isAttribute = true)
	Integer getBarHeight();
	
	@JsonIgnore
	RotationEnum getRotation();
	
	@JsonGetter(JRXmlConstants.ATTRIBUTE_rotation)
	@JacksonXmlProperty(localName = JRXmlConstants.ATTRIBUTE_rotation, isAttribute = true)
	RotationEnum getOwnRotation();
	
}
