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
package net.sf.jasperreports.components.spiderchart;

import java.awt.Color;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonInclude.Include;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;

import net.sf.jasperreports.components.charts.ChartPlot;
import net.sf.jasperreports.engine.xml.JRXmlConstants;
import net.sf.jasperreports.components.spiderchart.type.SpiderRotationEnum;
import net.sf.jasperreports.components.spiderchart.type.TableOrderEnum;
import net.sf.jasperreports.engine.JRExpression;
import net.sf.jasperreports.engine.JRFont;


/**
 * @author Sanda Zaharia (shertage@users.sourceforge.net)
 */
@JsonPropertyOrder({
	JRXmlConstants.ATTRIBUTE_backcolor,
	JRXmlConstants.ATTRIBUTE_backgroundAlpha,
	JRXmlConstants.ATTRIBUTE_foregroundAlpha,
	JRXmlConstants.ATTRIBUTE_rotation,
	"tableOrder",
	"webFilled",
	"startAngle",
	"headPercent",
	"interiorGap",
	JRXmlConstants.ATTRIBUTE_axisLineColor,
	"axisLineWidth",
	"labelGap",
	JRXmlConstants.ATTRIBUTE_labelColor,
	"maxValueExpression",
	JRXmlConstants.ELEMENT_labelFont
	})
public interface SpiderPlot extends ChartPlot
{

	/**
	 * 
	 */
	public JRExpression getMaxValueExpression();
	

	/**
	 * 
	 */
	public JRFont getLabelFont();

	
	/**
	 * 
	 */
	@JacksonXmlProperty(isAttribute = true)
	public SpiderRotationEnum getRotation();

	
	/**
	 * 
	 */
	@JacksonXmlProperty(isAttribute = true)
	public TableOrderEnum getTableOrder();

	
	/**
	 * 
	 */
	@JacksonXmlProperty(isAttribute = true)
	public Boolean getWebFilled();
	

	/**
	 * 
	 */
	@JacksonXmlProperty(isAttribute = true)
	public Double getStartAngle();
	

	/**
	 * 
	 */
	@JacksonXmlProperty(isAttribute = true)
	public Double getHeadPercent();
	

	/**
	 * 
	 */
	@JacksonXmlProperty(isAttribute = true)
	public Double getInteriorGap();
	

	/**
	 * 
	 */
	@JacksonXmlProperty(isAttribute = true)
	public Color getAxisLineColor();
	

	/**
	 * 
	 */
	@JacksonXmlProperty(isAttribute = true)
	public Float getAxisLineWidth();
	

	/**
	 * 
	 */
	@JacksonXmlProperty(isAttribute = true)
	public Double getLabelGap();
	

	/**
	 * 
	 */
	@JacksonXmlProperty(isAttribute = true)
	public Color getLabelColor();
}
