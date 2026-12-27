package com.gym.backend.security;

import com.gym.backend.entity.Owner;
import com.gym.backend.repository.OwnerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class OwnerUserDetailsService implements UserDetailsService {

    private final OwnerRepository ownerRepository;

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        Owner owner = ownerRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("Owner not found with email: " + email));

        // Default gym ID - in production, this would come from the owner's gym association
        UUID gymId = owner.getGym() != null ? owner.getGym().getId() : UUID.randomUUID();

        return UserDetailsImpl.build(owner, gymId);
    }

    public UserDetails loadUserById(UUID id) {
        Owner owner = ownerRepository.findById(id)
                .orElseThrow(() -> new UsernameNotFoundException("Owner not found with id: " + id));

        UUID gymId = owner.getGym() != null ? owner.getGym().getId() : UUID.randomUUID();
        return UserDetailsImpl.build(owner, gymId);
    }
}