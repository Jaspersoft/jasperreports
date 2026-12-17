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
 * along with JasperReports. If not, see <http://www.gnu.org/licenses/>.
 */
package net.sf.jasperreports.engine.util;

import java.util.List;

import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JRPrintFrame;
import net.sf.jasperreports.engine.base.VirtualizableElementList;

/**
 * Deep print element counts computed in a single traversal.
 * 
 * <p>
 * Two counts are computed for an element, both including the element itself and the elements nested in frames:
 * <ul>
 * <li>{@link #getDeepSize()} does not include the contents of frames that have virtualized element lists,
 * it is the same as {@link VirtualizableElementCounter} and is used for virtualization thresholds;</li>
 * <li>{@link #getTotalDeepSize()} also includes the contents of virtualized frames, 
 * by using the count kept by the list (see {@link VirtualizableElementList#totalDeepSize()})
 * without loading the virtualized data.</li>
 * </ul>
 * </p>
 * 
 * <p>
 * Elements that are not frames have no nested elements, no object is created for them.
 * </p>
 * 
 */
public final class PrintElementCounts
{

	private static final PrintElementCounts NONE = new PrintElementCounts(0, 0);
	private static final PrintElementCounts SINGLE = new PrintElementCounts(1, 1);
	
	private static final Counter COUNTER = new Counter();
	
	/**
	 * Computes the counts of an element.
	 * 
	 * @param element the element, can be <code>null</code>
	 * @return the counts of the element
	 */
	public static PrintElementCounts of(JRPrintElement element)
	{
		if (element == null)
		{
			return NONE;
		}
		
		// only frames have nested elements
		if (!(element instanceof JRPrintFrame))
		{
			return SINGLE;
		}
		
		MutableCounts counts = new MutableCounts();
		element.accept(COUNTER, counts);
		return new PrintElementCounts(counts.deepSize, counts.totalDeepSize);
	}
	
	private final int deepSize;
	private final int totalDeepSize;
	
	private PrintElementCounts(int deepSize, int totalDeepSize)
	{
		this.deepSize = deepSize;
		this.totalDeepSize = totalDeepSize;
	}

	/**
	 * Returns the deep count, not including the contents of virtualized frames.
	 * 
	 * @return the deep count
	 * @see VirtualizableElementCounter
	 */
	public int getDeepSize()
	{
		return deepSize;
	}

	/**
	 * Returns the total deep count, including the contents of virtualized frames.
	 * 
	 * @return the total deep count
	 */
	public int getTotalDeepSize()
	{
		return totalDeepSize;
	}
	
	private static class MutableCounts
	{
		int deepSize;
		int totalDeepSize;
	}
	
	private static class Counter extends UniformPrintElementVisitor<MutableCounts>
	{
		public Counter()
		{
			super(true);
		}

		@Override
		protected void visitElement(JRPrintElement element, MutableCounts counts)
		{
			++counts.deepSize;
			++counts.totalDeepSize;
		}

		@Override
		protected void visitFrameElements(List<JRPrintElement> elements, MutableCounts counts)
		{
			if (elements instanceof VirtualizableElementList)
			{
				// not visiting the elements, that would load the virtualized data
				counts.totalDeepSize += ((VirtualizableElementList) elements).totalDeepSize();
			}
			else
			{
				super.visitFrameElements(elements, counts);
			}
		}
	}
	
}
