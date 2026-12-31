package com.gym.backend.security;

import com.gym.backend.entity.Owner;
import com.gym.backend.exception.ForbiddenException;
import lombok.Getter;
import lombok.Setter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Getter
public class UserDetailsImpl implements org.springframework.security.core.userdetails.UserDetails {

    private UUID id;
    private UUID gymId;
    private String email;
    private String name;
    private String phoneNumber;
    private String password;
    private Collection<? extends GrantedAuthority> authorities;

    /**
     * Whether this owner may create, list or revoke onboarding invites.
     * Read from the owner row on every request, so demoting an admin takes
     * effect on their next call rather than after their token expires.
     */
    private boolean platformAdmin;

    /**
     * How this session signed in ({@code password} or {@code pin}), copied
     * from the JWT's auth_method claim by the authentication filter.
     */
    @Setter
    private String authMethod = JwtTokenProvider.AUTH_METHOD_PASSWORD;

    public UserDetailsImpl(UUID id, UUID gymId, String email, String name,
                           String phoneNumber, String password,
                           Collection<? extends GrantedAuthority> authorities,
                           boolean platformAdmin) {
        this.id = id;
        this.gymId = gymId;
        this.email = email;
        this.name = name;
        this.phoneNumber = phoneNumber;
        this.password = password;
        this.authorities = authorities;
        this.platformAdmin = platformAdmin;
    }

    /**
     * Credential changes (password, Razorpay keys, WhatsApp secrets) need a
     * password session: a PIN token is a quick dashboard unlock and must not
     * be able to re-key the account or rotate the integrations' secrets.
     * Dashboard use, members and the PIN endpoints themselves stay open.
     */
    public void requirePasswordSession() {
        if (JwtTokenProvider.AUTH_METHOD_PIN.equals(authMethod)) {
            throw new ForbiddenException("Sign in with your password to change this.");
        }
    }

    /**
     * Managing who gets an account at all needs the platform admin flag on
     * top of a password session — checked after {@link #requirePasswordSession()}
     * so a PIN token answers 403 for being a PIN token, not for lacking the
     * flag, and a non-admin owner answers 403 for lacking the flag.
     */
    public void requirePlatformAdmin() {
        if (!platformAdmin) {
            throw new ForbiddenException("Only the platform admin can manage invites.");
        }
    }

    public static UserDetailsImpl build(Owner owner, UUID gymId) {
        List<GrantedAuthority> authorities = List.of(
                new SimpleGrantedAuthority("ROLE_OWNER")
        );

        return new UserDetailsImpl(
                owner.getId(),
                gymId,
                owner.getEmail(),
                owner.getName(),
                owner.getPhoneNumber(),
                owner.getPassword(),
                authorities,
                Boolean.TRUE.equals(owner.getIsPlatformAdmin())
        );
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return true;
    }
}