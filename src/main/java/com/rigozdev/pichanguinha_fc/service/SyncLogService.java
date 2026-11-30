package com.rigozdev.pichanguinha_fc.service;

import com.rigozdev.pichanguinha_fc.entity.SyncLog;
import com.rigozdev.pichanguinha_fc.repository.SyncLogRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persiste el ciclo de vida de SyncLog en transacciones independientes (REQUIRES_NEW)
 * para garantizar auditoría incluso cuando una sincronización falla y revierte su transacción principal.
 */
@Service
public class SyncLogService {

	private final SyncLogRepository syncLogRepository;

	public SyncLogService(SyncLogRepository syncLogRepository) {
		this.syncLogRepository = syncLogRepository;
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public SyncLog startLog(String provider, String competitionCode, String syncType, Instant startedAt) {
		return syncLogRepository.save(new SyncLog(provider, competitionCode, syncType, startedAt));
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void markSuccess(Long syncLogId, int changesCount, Instant finishedAt) {
		syncLogRepository.findById(syncLogId).ifPresent(log -> {
			log.markSuccess(changesCount, finishedAt);
			syncLogRepository.save(log);
		});
	}

	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void markFailure(Long syncLogId, String errorMessage, Instant finishedAt) {
		syncLogRepository.findById(syncLogId).ifPresent(log -> {
			log.markFailure(errorMessage, finishedAt);
			syncLogRepository.save(log);
		});
	}
}
