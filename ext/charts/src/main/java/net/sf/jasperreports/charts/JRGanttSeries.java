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
package net.sf.jasperreports.charts;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

import net.sf.jasperreports.charts.design.JRDesignGanttSeries;
import net.sf.jasperreports.engine.JRCloneable;
import net.sf.jasperreports.engine.xml.JRXmlConstants;
import net.sf.jasperreports.engine.JRExpression;
import net.sf.jasperreports.engine.JRHyperlink;

/**
 * Represents the series for the Gantt dataset.
 * 
 * @author Peter Risko (peter@risko.hu)
 */
@JsonPropertyOrder({
	JRXmlConstants.ELEMENT_seriesExpression,
	JRXmlConstants.ELEMENT_taskExpression,
	JRXmlConstants.ELEMENT_subtaskExpression,
	JRXmlConstants.ELEMENT_startDateExpression,
	JRXmlConstants.ELEMENT_endDateExpression,
	JRXmlConstants.ELEMENT_percentExpression,
	JRXmlConstants.ELEMENT_labelExpression,
	JRXmlConstants.ELEMENT_itemHyperlink
	})
@JsonDeserialize(as = JRDesignGanttSeries.class)
public interface JRGanttSeries extends JRCloneable {

	/**
	 * @return the expression of the series name
	 */
	public JRExpression getSeriesExpression();

	/**
	 * @return the expression of the task name
	 */
	public JRExpression getTaskExpression();

	/**
	 * @return the expression of the subtask name
	 */
	public JRExpression getSubtaskExpression();

	/**
	 * @return the start date expression
	 */
	public JRExpression getStartDateExpression();

	/**
	 * @return the end date expression
	 */
	public JRExpression getEndDateExpression();

	/**
	 * @return the task percent expression
	 */
	public JRExpression getPercentExpression();

	/**
	 * @return the label expression
	 */
	public JRExpression getLabelExpression();


	/**
	 * Returns the hyperlink specification for chart items.
	 * <p>
	 * The hyperlink will be evaluated for every chart item and an image map will be created for the chart.
	 * </p>
	 *
	 * @return hyperlink specification for chart items
	 */
	public JRHyperlink getItemHyperlink();

}
