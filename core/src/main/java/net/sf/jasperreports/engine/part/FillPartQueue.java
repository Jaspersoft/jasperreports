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
package net.sf.jasperreports.engine.part;

import java.util.function.Supplier;

import net.sf.jasperreports.engine.JRException;

/**
 * 
 * @author Lucian Chirita (lucianc@users.sourceforge.net)
 */
public interface FillPartQueue
{

	FillPrintPart head();

	void beforeEvaluate(FillPart part) throws JRException;
	
	void fillPart(FillPart fillPart, EvaluatedPart evaluatedPart, Supplier<PartPrintOutput> localOutputSupplier) throws JRException;

	DelayedPrintPart appendDelayed(FillPart fillPart);

	void fillDelayed(DelayedPrintPart part, EvaluatedPart evaluatedPart, Supplier<PartPrintOutput> localOutputSupplier) throws JRException;

	/**
	 * Removes a delayed part from the queue without filling it, used when the part
	 * is not to be printed (e.g. its print when expression evaluated to false).
	 *
	 * <p>
	 * Implementations must make sure that the parts following the removed part
	 * are still appended to the output.
	 * </p>
	 *
	 * @param part the delayed part, previously returned by {@link #appendDelayed(FillPart)}
	 */
	void removeDelayed(DelayedPrintPart part) throws JRException;

	void finishParts() throws JRException;

	void dispose();

	void cancelParts();

	boolean useMainVirtualizationContext();

}