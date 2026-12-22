package com.minitienda.inventory.reservation;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class ReservationService {
    private final ReservationRepository repository;

    public ReservationService(ReservationRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public ReservationResult reserve(long orderId, List<ReservationLine> lines) {
        return repository.reserve(orderId, lines);
    }
}
