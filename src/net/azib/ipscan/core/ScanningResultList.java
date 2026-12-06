/*
  This file is a part of Angry IP Scanner source code,
  see http://www.angryip.org/ for more information.
  Licensed under GPLv2.
 */
package net.azib.ipscan.core;

import net.azib.ipscan.core.ScanningResult.ResultType;
import net.azib.ipscan.core.state.ScanningState;
import net.azib.ipscan.core.state.StateMachine;
import net.azib.ipscan.core.state.StateMachine.Transition;
import net.azib.ipscan.core.state.StateTransitionListener;
import net.azib.ipscan.feeders.Feeder;
import net.azib.ipscan.fetchers.Fetcher;
import net.azib.ipscan.fetchers.FetcherRegistry;

import java.net.InetAddress;
import java.util.*;

import static java.util.Collections.emptyList;

/**
 * The holder of scanning results.
 *
 * @author Anton Keks
 */
public class ScanningResultList implements Iterable<ScanningResult> {
	private static final int RESULT_LIST_INITIAL_SIZE = 1024;
	private static final int MAX_RESULTS = 1_000_000;
	
	private FetcherRegistry fetcherRegistry;
	// selected fetchers are cached here, because they may be changed in the registry already
	private List<Fetcher> selectedFetchers = emptyList();
	
	private List<ScanningResult> resultList = new ArrayList<>(RESULT_LIST_INITIAL_SIZE);
	private Map<InetAddress, Integer> resultIndexes = new HashMap<>(RESULT_LIST_INITIAL_SIZE);
		
	/** Feeder information that was used for this scan */
	private String feederInfo;
	/** Feeder name that was used for this scan */
	private String feederName;

	/** Information and statistics about the last scan */
	ScanInfo info;
	
	private ScanningResultComparator resultsComparator = new ScanningResultComparator();
	
	public ScanningResultList(FetcherRegistry fetcherRegistry) {
		this.fetcherRegistry = fetcherRegistry;
	}

	public ScanningResultList(FetcherRegistry fetcherRegistry, StateMachine stateMachine) {
		this(fetcherRegistry);
		stateMachine.addTransitionListener(new StopScanningListener());
	}

	/**
	 * @return selected fetchers that were used for the last scan
	 * Note: they may be different from {@link FetcherRegistry#getSelectedFetchers()}
	 */
	public List<Fetcher> getFetchers() {
		return selectedFetchers;
	}
		
	/**
	 * @return true if scanning results are available and can be used
	 */
	public boolean areResultsAvailable() {
		return !resultList.isEmpty();
	}
	
	/**
	 * @return true if scanning info is available and can be used
	 */
	public boolean isInfoAvailable() {
		return info != null;
	}

	/**
	 * @return the number of currently stored results (rows in the table)
	 */
	public synchronized int getItemCount() {
		return resultList.size();
	}

	/**
	 * @return feeder configuration information that was used for the last scan
	 */
	public String getFeederInfo() {
		return feederInfo;
	}
	
	/**
	 * @return feeder name that was used for the last scan
	 */
	public String getFeederName() {
		return feederName;
	}

	/**
	 * Creates the new results holder for particular address or returns an existing one.
	 * @return pre-initialized empty ScanningResult
	 */
	public synchronized ScanningResult createResult(InetAddress address) {
		info.numScanned++;
		var index = resultIndexes.get(address);
		if (index == null) {
			return new ScanningResult(address, fetcherRegistry.getSelectedFetchers().size());
		}
		return resultList.get(index);
	}

	/**
	 * Registers the provided results holder at the specified index in this list.
	 * This index will later be used to retrieve the result when redrawing items.
	 * TODO: index parameter is not really needed here - add method with index will not work with sparse lists anyway
	 */
	public synchronized void registerAtIndex(int index, ScanningResult result) {
		if (resultIndexes.put(result.getAddress(), index) != null)
			throw new IllegalStateException(result.getAddress() + " is already registered in the list");

		if (resultList.size() >= MAX_RESULTS) {
			resultIndexes.remove(result.getAddress());
			return;
		}

		result.resultList = this;
		resultList.add(index, result);

		// if the result is already ready, then update statistics right away
		// otherwise it will be done later
		if (result.isReady())
			updateStatistics(result);
	}
	
	/**
	 * @return true if the provided result holder exists in the list.
	 */
	public synchronized boolean isRegistered(ScanningResult result) {
		return resultIndexes.containsKey(result.getAddress());
	}	

	/**
	 * Updates statistics.
	 * @return the index of the result in the list, if it is registered.
	 */
	public synchronized int update(ScanningResult result) {
		// if now the result is ready, we need to update statistics
		if (result.isReady())
			updateStatistics(result);
	
		return resultIndexes.getOrDefault(result.getAddress(), -1);
	}

	/**
	 * Clears previous scanning results, prepares for a new scan.
	 */
	public synchronized void clear() {
		// clear the results
		resultList.clear();
		resultIndexes.clear();
	}

	/**
	 * Prepares for a new scan. Note: previous results are not automatically cleared.
	 * @param feeder the feeder that will be used for the scan
	 */
	public synchronized void initNewScan(Feeder feeder) {
		// reload currently selected fetchers
		selectedFetchers = new ArrayList<>(fetcherRegistry.getSelectedFetchers());
		// store feeder info for later
		this.feederInfo = feeder.getInfo();
		this.feederName = feeder.getName();
		// recreate info
		this.info = new ScanInfo();
	}

	/**
	 * @return ScanInfo instance that contains some additional information about the last scan.
	 */
	public ScanInfo getScanInfo() {
		return info;
	}
		
	/**
	 * @return an Iterator of scanning results
	 * 
	 * Note: the returned Iterator is not synchronized
	 */
	public synchronized Iterator<ScanningResult> iterator() {
		return resultList.iterator();
	}

	/**
	 * @return a thread-safe snapshot of the currently stored results,
	 * safe to iterate while a scan is concurrently adding results
	 */
	public synchronized List<ScanningResult> getResultsSnapshot() {
		return new ArrayList<>(resultList);
	}

	/**
	 * Removes all results except those with the provided addresses.
	 * Unlike the index-based {@link #remove(int[])}, this is immune to index shifts
	 * caused by results being added concurrently during an active scan.
	 * @param keepAddresses addresses of the results that must remain in the list
	 */
	public synchronized void removeExcept(Set<InetAddress> keepAddresses) {
		List<ScanningResult> newList = new ArrayList<>(RESULT_LIST_INITIAL_SIZE);
		Map<InetAddress, Integer> newMap = new HashMap<>(RESULT_LIST_INITIAL_SIZE);
		for (var result : resultList) {
			if (keepAddresses.contains(result.getAddress())) {
				newList.add(result);
				newMap.put(result.getAddress(), newList.size() - 1);
			}
		}
		resultList = newList;
		resultIndexes = newMap;
	}

	/**
	 * @return the results of the IP address, corresponding to an index
	 */
	public synchronized ScanningResult getResult(int index) {
		return resultList.get(index);
	}

	/**
	 * Removes the elements by the provided indices
	 * @param indices a sorted list of indices to remove
	 */
	public synchronized void remove(int[] indices) {
		// this rebuild is faster then a number of calls to remove()
		// however, a further speedup may be obtained by using a Set instead of binarySearch()
		List<ScanningResult> newList = new ArrayList<>(RESULT_LIST_INITIAL_SIZE);
		Map<InetAddress, Integer> newMap = new HashMap<>(RESULT_LIST_INITIAL_SIZE);
		for (var i = 0; i < resultList.size(); i++) {
			if (Arrays.binarySearch(indices, i) < 0) {
				newList.add(resultList.get(i));
				newMap.put(resultList.get(i).getAddress(), newList.size()-1);
			}
		}
		resultList = newList;
		resultIndexes = newMap;
	}
	
	/**
	 * Sorts by the specified column index.
	 */
	public synchronized void sort(int columnIndex, boolean ascending) {
		// setup comparator
		var comparator = resultsComparator.byIndex(columnIndex, ascending);
		resultList.sort(comparator);
		
		// now rebuild indexes
		resultIndexes = new HashMap<>(RESULT_LIST_INITIAL_SIZE);
		for (var i = 0; i < resultList.size(); i++) {
			resultIndexes.put(resultList.get(i).getAddress(), i);
		}
	}
	
	/**
	 * Finds the text in the result list (case-insensitive). 
	 * @param text the text to find
	 * @param startIndex the element to start from
	 * @return the index of found element, or -1
	 */
	public synchronized int findText(String text, int startIndex) {
		text = text.toLowerCase();
		for (var i = startIndex; i < resultList.size(); i++) {
			var scanningResult = resultList.get(i);
			
			for (var value : scanningResult.getValues()) {
				if (value != null && value.toString().toLowerCase().contains(text)) {						
					return i;
				}
			}
		}
		// not found
		return -1;
	}
	
	private void updateStatistics(ScanningResult result) {
		if (info == null) {
			return;
		}
		var oldType = result.getStatisticsType();
		var newType = result.getType();
		if (oldType == newType) {
			return;
		}
		// remove the previous contribution of this result
		if (oldType == ResultType.ALIVE) {
			info.numAlive--;
		}
		else if (oldType == ResultType.WITH_PORTS) {
			info.numAlive--;
			info.numWithPorts--;
		}
		// add the new contribution
		if (newType == ResultType.ALIVE) {
			info.numAlive++;
		}
		else if (newType == ResultType.WITH_PORTS) {
			info.numAlive++;
			info.numWithPorts++;
		}
		result.setStatisticsType(newType);
	}

	public int getFetcherIndex(String fetcherId) {
		var index = 0;
		for (var fetcher : getFetchers()) {
			if (fetcherId.equals(fetcher.getId())) return index;
			index++;
		}
		return -1;
	}

	/**
	 * Re-aligns the cached fetcher list and all stored results to a new selected-fetcher
	 * order (e.g. after a fetcher was added or the columns were reordered). Existing values
	 * are preserved at their fetchers' new positions; slots for newly added fetchers are left
	 * empty (null) so they can be populated afterwards.
	 *
	 * @param newSelected the new selected fetchers in their desired order
	 */
	public synchronized void syncFetchers(List<Fetcher> newSelected) {
		var oldOrder = new ArrayList<Fetcher>(selectedFetchers);
		selectedFetchers = new ArrayList<>(newSelected);

		// precompute old positions of the new fetchers once, to avoid
		// indexOf() calls inside the per-result loop
		var positions = new int[newSelected.size()];
		for (var i = 0; i < newSelected.size(); i++) {
			positions[i] = oldOrder.indexOf(newSelected.get(i));
		}

		for (var result : resultList) {
			var oldValues = result.getValues();
			var newValues = new Object[newSelected.size()];
			for (var i = 0; i < newSelected.size(); i++) {
				var oldPos = positions[i];
				if (oldPos >= 0 && oldPos < oldValues.size())
					newValues[i] = oldValues.get(oldPos);
				else
					newValues[i] = null;
			}
			result.setValues(newValues);
		}
	}

	/**
	 * Additional information about the last scan
	 */
	public static class ScanInfo {
		protected boolean scanFinished;
		protected boolean scanAborted;

		protected long startTime = System.currentTimeMillis();
		protected long endTime;
		protected int numScanned;
		protected int numAlive;
		protected int numWithPorts;	
		
		/**
		 * @return total scan time, in milliseconds.
		 * If scan is not finished yet, then shows the time from start until now.
		 */
		public long getScanTime() {
			var endTime = this.endTime;
			if (endTime == 0)
				endTime = System.currentTimeMillis();
			return endTime - startTime;
		}
		
		/**
		 * @return total number of scanned hosts
		 */
		public int getHostCount() {
			return numScanned;
		}
		
		/**
		 * @return number of alive hosts
		 */
		public int getAliveCount() {
			return numAlive;
		}
		
		/**
		 * @return number of hosts with some scanned ports open
		 */
		public int getWithPortsCount() {
			return numWithPorts;
		}

		/**
		 * @return true if the scan is completed (not aborted) 
		 */
		public boolean isCompletedNormally() {
			return scanFinished && !scanAborted;
		}
	}
	
	class StopScanningListener implements StateTransitionListener {
		public void transitionTo(ScanningState state, Transition transition) {
			synchronized (ScanningResultList.this) {
				if (transition == Transition.COMPLETE && state == ScanningState.IDLE) {
					info.endTime = System.currentTimeMillis();
					info.scanFinished = true;
				}
				else 
				if (state == ScanningState.KILLING) {
					info.scanAborted = true;
				}
			}
		}
	}
}
