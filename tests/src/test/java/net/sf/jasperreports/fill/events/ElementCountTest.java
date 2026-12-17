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
package net.sf.jasperreports.fill.events;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

import net.sf.jasperreports.Report;
import net.sf.jasperreports.bands.splittypeprevent.SplitTypePreventTest;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JRPrintPage;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.SimpleJasperReportsContext;
import net.sf.jasperreports.engine.base.JRVirtualPrintPage;
import net.sf.jasperreports.engine.fill.JRFillContext;
import net.sf.jasperreports.engine.fill.JRFiller;
import net.sf.jasperreports.engine.fill.JRGzipVirtualizer;
import net.sf.jasperreports.engine.fill.ReportFiller;
import net.sf.jasperreports.engine.fill.events.PrintElementAddedEvent;
import net.sf.jasperreports.engine.fill.events.ReportFillEndedEvent;
import net.sf.jasperreports.engine.fill.events.ReportFillListenerProvider;
import net.sf.jasperreports.engine.util.DeepPrintElementCounter;

/**
 * Tests counting the elements of generated reports via {@link PrintElementAddedEvent} 
 * and {@link ReportFillEndedEvent}.
 * 
 * <p>
 * The count collected by the listeners is compared with the deep element count of the generated report pages.
 * Each report is filled without a virtualizer and with a virtualizer that virtualizes frames,
 * and the counts are expected to be the same.
 * </p>
 * 
 */
public class ElementCountTest
{
	
	private static final String SPLIT_TYPE_PREVENT_FOLDER = "net/sf/jasperreports/bands/splittypeprevent/";
	private static final int SPLIT_TYPE_PREVENT_REPORTS = 47;
	
	/**
	 * Element counts collected by the listeners of a single report fill.
	 */
	protected static class FillCount
	{
		private final LongAdder elementCount = new LongAdder();
		private final AtomicInteger endedEvents = new AtomicInteger();
		private volatile Boolean success;
		private volatile JasperPrint endedPrint;
	}
	
	protected static class CountingListenerProvider implements ReportFillListenerProvider
	{
		private final List<FillCount> fills = Collections.synchronizedList(new ArrayList<>());

		@Override
		public void produce(JRFillContext fillContext, ListenerConsumer consumer)
		{
			FillCount fillCount = new FillCount();
			fills.add(fillCount);
			
			consumer.accept(PrintElementAddedEvent.class, 
					event -> fillCount.elementCount.add(event.getDeepElementCount()));
			consumer.accept(ReportFillEndedEvent.class, event ->
			{
				fillCount.endedEvents.incrementAndGet();
				fillCount.success = event.isSuccess();
				fillCount.endedPrint = event.getJasperPrint();
			});
		}
		
		public FillCount singleFill()
		{
			assert fills.size() == 1 : "expected a single fill, got " + fills.size();
			return fills.get(0);
		}
	}
	
	@FunctionalInterface
	protected interface ParametersFactory
	{
		Map<String, Object> create() throws JRException, IOException;
	}
	
	@DataProvider
	public Object[][] reports()
	{
		List<Object[]> reports = new ArrayList<>();
		
		reports.add(new Object[] {"net/sf/jasperreports/virtualization/VirtualizedFrames.jrxml", 
				(ParametersFactory) HashMap::new});
		reports.add(new Object[] {"net/sf/jasperreports/virtualization/VirtualizedFramesParent.jrxml", 
				(ParametersFactory) () -> parameters("VirtualizedFramesSubreport", 
						compile("net/sf/jasperreports/virtualization/VirtualizedFrames.jrxml"))});
		reports.add(new Object[] {"net/sf/jasperreports/fill/events/ElementCountNestedFrames.jrxml", 
				(ParametersFactory) () -> parameters("FramesReport", 
						compile("net/sf/jasperreports/virtualization/VirtualizedFrames.jrxml"))});
		reports.add(new Object[] {"net/sf/jasperreports/fill/events/ElementCountBook.jrxml", 
				(ParametersFactory) () ->
				{
					Map<String, Object> params = parameters("FramesReport", 
							compile("net/sf/jasperreports/virtualization/VirtualizedFrames.jrxml"));
					params.put("FramesParentReport", 
							compile("net/sf/jasperreports/virtualization/VirtualizedFramesParent.jrxml"));
					return params;
				}});
		reports.add(new Object[] {"net/sf/jasperreports/virtualization/GroupKeepTogether.jrxml", 
				(ParametersFactory) HashMap::new});
		reports.add(new Object[] {"net/sf/jasperreports/crosstabs/CrosstabReport.1.jrxml", 
				(ParametersFactory) HashMap::new});
		reports.add(new Object[] {"net/sf/jasperreports/crosstabs/CrosstabStretchReport.1.jrxml", 
				(ParametersFactory) HashMap::new});
		reports.add(new Object[] {"net/sf/jasperreports/components/TableReturn.jrxml", 
				(ParametersFactory) HashMap::new});
		reports.add(new Object[] {"net/sf/jasperreports/components/ListWithSubreportReturn.jrxml", 
				(ParametersFactory) () -> parameters("subreport", 
						compile("net/sf/jasperreports/components/SubreportForReturn.jrxml"))});
		
		// split type prevent bands are filled, discarded and filled again on a new page
		for (int i = 1; i <= SPLIT_TYPE_PREVENT_REPORTS; i++)
		{
			reports.add(new Object[] {SPLIT_TYPE_PREVENT_FOLDER + "SplitTypePreventReport." + i + ".jrxml", 
					(ParametersFactory) () -> parameters("TEST", new SplitTypePreventTest())});
		}
		
		return reports.toArray(new Object[reports.size()][]);
	}
	
	@Test(dataProvider = "reports")
	public void elementCount(String jrxml, ParametersFactory parametersFactory) throws JRException, IOException
	{
		JasperReport report = compile(jrxml);
		
		CountingListenerProvider plainProvider = new CountingListenerProvider();
		JasperPrint plainPrint;
		try
		{
			plainPrint = fill(report, parametersFactory.create(), plainProvider, false);
		}
		catch (JRException | RuntimeException e)
		{
			// some reports fail by design, they have error digests as reference
			String errorReference = jrxml.substring(0, jrxml.length() - ".jrxml".length()) + ".err.sha";
			if (ElementCountTest.class.getClassLoader().getResource(errorReference) == null)
			{
				throw e;
			}
			
			FillCount fill = plainProvider.singleFill();
			assert fill.endedEvents.get() == 1;
			assert Boolean.FALSE.equals(fill.success);
			return;
		}
		
		int expectedCount = deepCount(plainPrint);
		assert expectedCount > 0 : "no elements in " + jrxml;
		
		FillCount plainFill = plainProvider.singleFill();
		checkEnded(plainFill, plainPrint);
		assert plainFill.elementCount.sum() == expectedCount
				: jrxml + " counted " + plainFill.elementCount.sum() + " elements, expected " + expectedCount;
		
		CountingListenerProvider virtualizedProvider = new CountingListenerProvider();
		JasperPrint virtualizedPrint = fill(report, parametersFactory.create(), virtualizedProvider, true);
		try
		{
			FillCount virtualizedFill = virtualizedProvider.singleFill();
			checkEnded(virtualizedFill, virtualizedPrint);
			assert virtualizedFill.elementCount.sum() == expectedCount
					: jrxml + " counted " + virtualizedFill.elementCount.sum() 
					+ " elements with virtualization, expected " + expectedCount;
			// this loads the virtualized data
			assert deepCount(virtualizedPrint) == expectedCount;
		}
		finally
		{
			disposeVirtualizer(virtualizedPrint);
		}
	}
	
	@Test
	public void elementCountFailedFill() throws JRException, IOException
	{
		JasperReport report = compile("net/sf/jasperreports/fill/events/ElementCountError.jrxml");
		CountingListenerProvider provider = new CountingListenerProvider();
		
		SimpleJasperReportsContext context = jasperReportsContext(provider, false);
		try
		{
			JasperFillManager.getInstance(context).fill(report, reportParameters(new HashMap<>(), false));
			assert false : "fill expected to fail";
		}
		catch (JRException | RuntimeException e)
		{
			// expected, division by zero at the third record
		}
		
		FillCount fill = provider.singleFill();
		assert fill.endedEvents.get() == 1;
		assert Boolean.FALSE.equals(fill.success);
		// the elements of the first two records
		assert fill.elementCount.sum() == 2 : "counted " + fill.elementCount.sum();
	}

	@Test
	public void elementCountAddedListeners() throws JRException, IOException
	{
		JasperReport report = compile("net/sf/jasperreports/fill/events/ElementCountNestedFrames.jrxml");
		Map<String, Object> params = reportParameters(parameters("FramesReport", 
				compile("net/sf/jasperreports/virtualization/VirtualizedFrames.jrxml")), false);
		
		// listeners added directly to the filler, no listener provider extensions
		FillCount fillCount = new FillCount();
		ReportFiller filler = JRFiller.createReportFiller(new SimpleJasperReportsContext(), report);
		filler.addFillEventListener(PrintElementAddedEvent.class, 
				event -> fillCount.elementCount.add(event.getDeepElementCount()));
		filler.addFillEventListener(ReportFillEndedEvent.class, event ->
		{
			fillCount.endedEvents.incrementAndGet();
			fillCount.success = event.isSuccess();
			fillCount.endedPrint = event.getJasperPrint();
		});
		JasperPrint print = filler.fill(params);
		
		checkEnded(fillCount, print);
		int expectedCount = deepCount(print);
		assert expectedCount > 0;
		assert fillCount.elementCount.sum() == expectedCount 
				: "counted " + fillCount.elementCount.sum() + " elements, expected " + expectedCount;
		
		try
		{
			filler.addFillEventListener(ReportFillEndedEvent.class, event -> {});
			assert false : "adding listeners after the fill expected to fail";
		}
		catch (IllegalStateException e)
		{
			// expected
		}
	}

	protected void checkEnded(FillCount fill, JasperPrint print)
	{
		assert fill.endedEvents.get() == 1 : "got " + fill.endedEvents.get() + " fill ended events";
		assert Boolean.TRUE.equals(fill.success);
		assert fill.endedPrint == print;
	}
	
	protected JasperPrint fill(JasperReport report, Map<String, Object> params, 
			CountingListenerProvider provider, boolean virtualized) throws JRException
	{
		SimpleJasperReportsContext context = jasperReportsContext(provider, virtualized);
		Map<String, Object> reportParams = reportParameters(params, virtualized);
		return JasperFillManager.getInstance(context).fill(report, reportParams);
	}

	protected SimpleJasperReportsContext jasperReportsContext(CountingListenerProvider provider, boolean virtualized)
	{
		SimpleJasperReportsContext context = new SimpleJasperReportsContext();
		context.setExtensions(ReportFillListenerProvider.class, Collections.singletonList(provider));
		if (virtualized)
		{
			// virtualize frames with more than a few elements
			context.setProperty("net.sf.jasperreports.virtual.page.element.size", "5");
		}
		return context;
	}

	protected Map<String, Object> reportParameters(Map<String, Object> params, boolean virtualized)
	{
		params.put(JRParameter.REPORT_LOCALE, Locale.US);
		params.put(JRParameter.REPORT_TIME_ZONE, TimeZone.getTimeZone("GMT"));
		if (virtualized)
		{
			params.put(JRParameter.REPORT_VIRTUALIZER, new JRGzipVirtualizer(2));
		}
		return params;
	}
	
	protected static int deepCount(JasperPrint print)
	{
		int count = 0;
		for (JRPrintPage page : print.getPages())
		{
			count += DeepPrintElementCounter.count(page.getElements());
		}
		return count;
	}
	
	protected static void disposeVirtualizer(JasperPrint print)
	{
		if (print != null && !print.getPages().isEmpty() 
				&& print.getPages().get(0) instanceof JRVirtualPrintPage)
		{
			((JRVirtualPrintPage) print.getPages().get(0)).getVirtualizationContext().getVirtualizer().cleanup();
		}
	}
	
	protected static Map<String, Object> parameters(String name, Object value)
	{
		Map<String, Object> params = new HashMap<>();
		params.put(name, value);
		return params;
	}
	
	protected static JasperReport compile(String jrxml) throws JRException, IOException
	{
		return new Report(jrxml, null).compileReport();
	}
}
