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
package net.sf.jasperreports.engine.fill;

import java.sql.Connection;
import java.util.Map;

import org.apache.commons.javaflow.api.continuable;

import net.sf.jasperreports.engine.JRDataSource;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.fill.events.ReportEventListener;
import net.sf.jasperreports.engine.fill.events.ReportFillEvent;
import net.sf.jasperreports.engine.fill.events.ReportFillListenerProvider;

/**
 * @author Lucian Chirita (lucianc@users.sourceforge.net)
 */
public interface ReportFiller
{

	@continuable
	JasperPrint fill(Map<String, Object> parameters, Connection connection) throws JRException;

	@continuable
	JasperPrint fill(Map<String, Object> parameters, JRDataSource dataSource) throws JRException;

	@continuable
	JasperPrint fill(Map<String, Object> parameters) throws JRException;

	void addFillListener(FillListener listener);

	/**
	 * Adds a listener for a type of events triggered during the fill of this report.
	 * 
	 * <p>
	 * Unlike listeners produced by {@link ReportFillListenerProvider} extensions, which are created for every fill,
	 * listeners added by this method only apply to the fill of this filler.
	 * The listeners need to be added before the fill starts, and only on the filler of the master report.
	 * </p>
	 * 
	 * @param eventType the type of events
	 * @param listener the listener
	 * @see ReportFillListenerProvider.ListenerConsumer
	 */
	<T extends ReportFillEvent> void addFillEventListener(Class<T> eventType, 
			ReportEventListener<? super T> listener);

	void cancelFill() throws JRException;

	boolean isPageFinal(int pageIndex);

	JRFillContext getFillContext();

}
