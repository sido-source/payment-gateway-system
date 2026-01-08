package com.secureMyPayments.application;

import com.secureMyPayments.domain.authorization.Authorization;

import java.util.Optional;

/**
 * Repository port for Authorization persistence
 * 
 * Hexagonal Architecture: Secondary Port
 * Infrastructure layer implements this
 */
public interface AuthorizationRepository {
    
    /**
     * Save authorization (create or update)
     */
    Authorization save(Authorization authorization);
    
    /**
     * Find authorization by ID
     */
    Optional<Authorization> findById(String authorizationId);
    
    /**
     * Find authorization by merchant reference
     */
    Optional<Authorization> findByMerchantReference(String merchantReference);
    
    /**
     * Find authorization by PSP reference
     */
    Optional<Authorization> findByPspReference(String pspReference);
}
