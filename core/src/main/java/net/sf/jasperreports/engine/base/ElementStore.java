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
package net.sf.jasperreports.engine.base;

import java.util.function.Consumer;

import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.fill.JRVirtualizationContext;

/**
 * @author Lucian Chirita (lucianc@users.sourceforge.net)
 */
public interface ElementStore extends VirtualizablePageElements
{
	int size();
	
	default int deepSize()
	{
		throw new UnsupportedOperationException();
	}

	/**
	 * Returns the deep count of the stored elements, including the contents of nested frames
	 * that have virtualized element lists.
	 * 
	 * <p>
	 * Unlike {@link #deepSize()}, which is used for virtualization thresholds and does not include
	 * the contents of nested virtualized lists, this count covers all the elements in the store.
	 * The count is only kept during the report fill.
	 * </p>
	 *
	 * <p>
	 * The method is called during the report fill, on the stores of the pages being filled,
	 * when elements are added to or removed from a store and when computing the element counts
	 * for {@link net.sf.jasperreports.engine.fill.events.PrintElementAddedEvent}.
	 * Stores that are not used during the fill and that cannot compute the count without
	 * loading their elements (for instance read-only stores for already generated pages)
	 * can rely on the default implementation, which throws {@link UnsupportedOperationException}.
	 * </p>
	 *
	 * @return the total deep count of the stored elements
	 * @throws UnsupportedOperationException if the store does not support the count
	 * @see net.sf.jasperreports.engine.util.PrintElementCounts
	 */
	default int totalDeepSize()
	{
		throw new UnsupportedOperationException();
	}

	JRPrintElement get(int index);

	boolean add(JRPrintElement element);

	boolean add(int index, JRPrintElement element);

	JRPrintElement set(int index, JRPrintElement element);

	JRPrintElement remove(int index);
	
	void dispose();

	void updatePage(JRVirtualPrintPage page);
	
	void updateContext(JRVirtualizationContext context, JRVirtualPrintPage page);

	void transferElements(Consumer<JRPrintElement> consumer);
}