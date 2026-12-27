-- =====================================================
-- Database Migration: Initial Schema
-- Created: 2024-01-01
-- =====================================================

-- Gyms table
CREATE TABLE gyms (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(255) NOT NULL,
    phone_number VARCHAR(50),
    address TEXT,
    timezone VARCHAR(100) DEFAULT 'Asia/Kolkata',
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (name)
);

-- Owners table
CREATE TABLE owners (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(255) NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    password VARCHAR(500) NOT NULL,
    phone_number VARCHAR(50) UNIQUE,
    pin VARCHAR(100),
    is_active BOOLEAN DEFAULT true,
    gym_id UUID REFERENCES gyms(id),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

-- Membership plans table
CREATE TABLE membership_plans (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(255) NOT NULL,
    duration_months INTEGER NOT NULL,
    base_price DECIMAL(19,4) NOT NULL,
    is_active BOOLEAN DEFAULT true,
    gym_id UUID REFERENCES gyms(id),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

-- Members table
CREATE TABLE members (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name VARCHAR(255) NOT NULL,
    phone_number VARCHAR(50) NOT NULL,
    email VARCHAR(255),
    membership_start_date DATE,
    membership_expiry_date DATE,
    membership_amount DECIMAL(19,4),
    payment_status VARCHAR(50) DEFAULT 'PENDING',
    notes TEXT,
    is_active BOOLEAN DEFAULT true,
    registration_source VARCHAR(50) DEFAULT 'ONLINE',
    qr_code VARCHAR(255),
    gym_id UUID REFERENCES gyms(id),
    plan_id UUID REFERENCES membership_plans(id),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (phone_number, gym_id)
);

-- Memberships table
CREATE TABLE memberships (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    member_id UUID NOT NULL REFERENCES members(id),
    plan_id UUID NOT NULL REFERENCES membership_plans(id),
    start_date DATE NOT NULL,
    expiry_date DATE NOT NULL,
    amount DECIMAL(19,4) NOT NULL,
    status VARCHAR(50) DEFAULT 'ACTIVE',
    renewal_count INTEGER DEFAULT 0,
    previous_membership_id UUID REFERENCES memberships(id),
    gym_id UUID REFERENCES gyms(id),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_memberships_member_id ON memberships (member_id);
CREATE INDEX IF NOT EXISTS idx_memberships_status ON memberships (status);

-- Payments table
CREATE TABLE payments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    member_id UUID NOT NULL REFERENCES members(id),
    membership_id UUID REFERENCES memberships(id),
    amount DECIMAL(19,4) NOT NULL,
    payment_method VARCHAR(50) NOT NULL,
    payment_status VARCHAR(50) DEFAULT 'PENDING',
    transaction_id VARCHAR(255),
    payment_date DATE,
    receipt_url TEXT,
    notes TEXT,
    recorded_by VARCHAR(255),
    gym_id UUID REFERENCES gyms(id),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_payments_member_id ON payments (member_id);
CREATE INDEX IF NOT EXISTS idx_payments_transaction_id ON payments (transaction_id);

-- Reminders table
CREATE TABLE reminders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    member_id UUID REFERENCES members(id),
    reminder_type VARCHAR(50) NOT NULL,
    scheduled_time TIMESTAMP WITH TIME ZONE NOT NULL,
    sent_time TIMESTAMP WITH TIME ZONE,
    status VARCHAR(50) DEFAULT 'PENDING',
    message_content TEXT,
    retry_count INTEGER DEFAULT 0,
    failure_reason TEXT,
    whatsapp_message_id VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_reminders_member_id ON reminders (member_id);
CREATE INDEX IF NOT EXISTS idx_reminders_scheduled_time ON reminders (scheduled_time);
CREATE INDEX IF NOT EXISTS idx_reminders_status ON reminders (status);

-- WhatsApp message logs table
CREATE TABLE whatsapp_message_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    member_id UUID REFERENCES members(id),
    message_id VARCHAR(255) NOT NULL,
    recipient_phone VARCHAR(50) NOT NULL,
    message_type VARCHAR(50) NOT NULL,
    content TEXT,
    status VARCHAR(50) DEFAULT 'SENT',
    sent_time TIMESTAMP WITH TIME ZONE,
    error_message TEXT,
    metadata TEXT,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_whatsapp_member_id ON whatsapp_message_logs (member_id);
CREATE INDEX IF NOT EXISTS idx_whatsapp_message_id ON whatsapp_message_logs (message_id);
CREATE INDEX IF NOT EXISTS idx_whatsapp_status ON whatsapp_message_logs (status);

-- WhatsApp authorized numbers table
CREATE TABLE whatsapp_authorized_numbers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    phone_number VARCHAR(50) NOT NULL UNIQUE,
    contact_name VARCHAR(255),
    is_owner BOOLEAN DEFAULT true,
    is_active BOOLEAN DEFAULT true,
    webhook_secret VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

-- Public registration requests table
CREATE TABLE public_registration_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name VARCHAR(255) NOT NULL,
    phone_number VARCHAR(50) NOT NULL,
    email VARCHAR(255),
    selected_plan_id UUID,
    qr_code_token VARCHAR(255),
    status VARCHAR(50) DEFAULT 'PENDING',
    notes TEXT,
    ip_address VARCHAR(45),
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    activated_at TIMESTAMP WITH TIME ZONE
);

-- Audit logs table
CREATE TABLE audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    action VARCHAR(255) NOT NULL,
    entity_type VARCHAR(100),
    entity_id VARCHAR(255),
    details TEXT,
    ip_address VARCHAR(45),
    user_agent TEXT,
    recorded_by VARCHAR(255),
    timestamp TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_audit_action ON audit_logs (action);
CREATE INDEX IF NOT EXISTS idx_audit_timestamp ON audit_logs (timestamp);
CREATE INDEX IF NOT EXISTS idx_audit_entity_type ON audit_logs (entity_type);

-- Gym settings table
CREATE TABLE gym_settings (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    gym_id UUID REFERENCES gyms(id),
    setting_key VARCHAR(255) NOT NULL,
    setting_value TEXT,
    description TEXT,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

-- Webhook events table
CREATE TABLE webhook_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    provider VARCHAR(100) NOT NULL,
    event_type VARCHAR(255) NOT NULL,
    signature VARCHAR(255),
    payload TEXT,
    processed BOOLEAN DEFAULT false,
    processed_at TIMESTAMP WITH TIME ZONE,
    error_message TEXT,
    created_at TIMESTAMP WITH TIME ZONE DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_webhook_signature ON webhook_events (signature);
CREATE INDEX IF NOT EXISTS idx_webhook_created_at ON webhook_events (created_at);

-- Enable UUID generation extension
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
CREATE EXTENSION IF NOT EXISTS "pgcrypto";