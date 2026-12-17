-- =============================================================================
-- V2__seed_sample_data.sql
-- LOCAL / DEMO DATA ONLY. These accounts use well-known passwords; do not run
-- this migration against any shared or production database.
--
-- Test accounts (password is hashed with BCrypt via pgcrypto at migration time;
-- Spring's BCryptPasswordEncoder accepts the $2a$ format):
--   customer@smartcommerce.test   / Customer@123  -> CUSTOMER
--   customer2@smartcommerce.test  / Customer@123  -> CUSTOMER
--   agent@smartcommerce.test      / Agent@123     -> SUPPORT_AGENT
--   admin@smartcommerce.test      / Admin@123     -> ADMIN
--
-- Fixed UUIDs make the data easy to reference from tests and curl examples:
--   users     a0000000-0000-4000-8000-0000000000NN
--   products  b0000000-0000-4000-8000-0000000000NN
--   orders    c0000000-0000-4000-8000-0000000000NN
--   incidents d0000000-0000-4000-8000-0000000000NN
--
-- Embeddings are intentionally NULL: the ai-service backfills product_embeddings
-- and policy_chunks.embedding with its EmbeddingProvider (AI_PROVIDER=mock by default).
-- =============================================================================

-- -----------------------------------------------------------------------------
-- Roles
-- -----------------------------------------------------------------------------
INSERT INTO roles (id, name, description) VALUES
    (1, 'CUSTOMER',      'Shops, places orders and reports incidents'),
    (2, 'SUPPORT_AGENT', 'Triages incidents and approves/rejects refunds, replacements and cancellations'),
    (3, 'ADMIN',         'Full administrative access, including approvals');

-- -----------------------------------------------------------------------------
-- Users
-- -----------------------------------------------------------------------------
INSERT INTO users (id, email, password_hash, full_name, phone) VALUES
    ('a0000000-0000-4000-8000-000000000001', 'customer@smartcommerce.test',
        crypt('Customer@123', gen_salt('bf', 10)), 'Priya Sharma', '+91-9000000001'),
    ('a0000000-0000-4000-8000-000000000002', 'customer2@smartcommerce.test',
        crypt('Customer@123', gen_salt('bf', 10)), 'Arjun Mehta',  '+91-9000000002'),
    ('a0000000-0000-4000-8000-000000000003', 'agent@smartcommerce.test',
        crypt('Agent@123',    gen_salt('bf', 10)), 'Sam Support',  NULL),
    ('a0000000-0000-4000-8000-000000000004', 'admin@smartcommerce.test',
        crypt('Admin@123',    gen_salt('bf', 10)), 'Alex Admin',   NULL);

INSERT INTO user_roles (user_id, role_id) VALUES
    ('a0000000-0000-4000-8000-000000000001', 1),
    ('a0000000-0000-4000-8000-000000000002', 1),
    ('a0000000-0000-4000-8000-000000000003', 2),
    ('a0000000-0000-4000-8000-000000000004', 3);

-- -----------------------------------------------------------------------------
-- Products (INR)
-- -----------------------------------------------------------------------------
INSERT INTO products (id, sku, name, description, category, brand, price, stock_quantity, image_url) VALUES
    ('b0000000-0000-4000-8000-000000000001', 'ELEC-AUD-001', 'Aurora Wireless Noise-Cancelling Headphones',
        'Over-ear Bluetooth 5.3 headphones with active noise cancellation, 40-hour battery life, fast USB-C charging and a foldable design for travel.',
        'electronics', 'Aurora', 7999.00, 42, '/images/products/aurora-headphones.jpg'),
    ('b0000000-0000-4000-8000-000000000002', 'ELEC-AUD-002', 'Pulse True Wireless Earbuds',
        'Compact in-ear earbuds with IPX5 sweat resistance, touch controls, low-latency gaming mode and a 24-hour charging case. Great for workouts and commuting.',
        'electronics', 'Pulse', 2499.00, 120, '/images/products/pulse-earbuds.jpg'),
    ('b0000000-0000-4000-8000-000000000003', 'ELEC-LAP-001', 'Nimbus 14 Ultrabook (16GB RAM, 512GB SSD)',
        'Lightweight 14-inch laptop, 1.2 kg aluminium body, 16GB RAM, 512GB NVMe SSD, full-HD IPS display and up to 12 hours of battery. Ideal for students and remote work.',
        'electronics', 'Nimbus', 64999.00, 15, '/images/products/nimbus-14.jpg'),
    ('b0000000-0000-4000-8000-000000000004', 'ELEC-ACC-001', 'Volt 20000mAh Power Bank',
        'High-capacity 20000mAh power bank with 22.5W fast charging, dual USB-A plus USB-C ports and LED charge indicator. Charges a phone four times.',
        'electronics', 'Volt', 1899.00, 200, '/images/products/volt-powerbank.jpg'),
    ('b0000000-0000-4000-8000-000000000005', 'FOOT-RUN-001', 'TrailRunner Men''s Running Shoes',
        'Breathable mesh running shoes with cushioned EVA midsole and grippy rubber outsole for road and light trail running.',
        'footwear', 'TrailRunner', 3499.00, 60, '/images/products/trailrunner-men.jpg'),
    ('b0000000-0000-4000-8000-000000000006', 'FOOT-WLK-001', 'Cloudstep Women''s Walking Shoes',
        'Lightweight slip-on walking shoes with memory-foam insole, flexible sole and washable knit upper for all-day comfort.',
        'footwear', 'Cloudstep', 2999.00, 55, '/images/products/cloudstep-women.jpg'),
    ('b0000000-0000-4000-8000-000000000007', 'APP-TSH-001', 'Organic Cotton Crew T-Shirt',
        'Soft 100% organic cotton crew-neck t-shirt, pre-shrunk, available in multiple colours. Everyday casual wear.',
        'apparel', 'EarthWear', 699.00, 300, '/images/products/organic-tee.jpg'),
    ('b0000000-0000-4000-8000-000000000008', 'APP-JKT-001', 'Monsoon Waterproof Rain Jacket',
        'Packable waterproof rain jacket with sealed seams, adjustable hood and ventilated back. Built for Indian monsoon commutes and treks.',
        'apparel', 'Monsoon', 2299.00, 40, '/images/products/monsoon-jacket.jpg'),
    ('b0000000-0000-4000-8000-000000000009', 'HOME-KIT-001', 'Brewmaster Stainless Steel French Press (1L)',
        'Double-walled stainless steel French press coffee maker with 4-level filtration. Keeps coffee hot for an hour.',
        'home-kitchen', 'Brewmaster', 1499.00, 80, '/images/products/brewmaster-press.jpg'),
    ('b0000000-0000-4000-8000-000000000010', 'HOME-KIT-002', 'Copper-Bottom Pressure Cooker 5L',
        'ISI-certified 5-litre stainless steel pressure cooker with copper-clad base for even heating. Works on gas and induction stoves.',
        'home-kitchen', 'Rasoi', 2799.00, 35, '/images/products/rasoi-cooker.jpg'),
    ('b0000000-0000-4000-8000-000000000011', 'FURN-CHR-001', 'ErgoMesh Office Chair',
        'Ergonomic mesh office chair with adjustable lumbar support, 3D armrests, seat-height adjustment and 120-degree recline for long work-from-home days.',
        'furniture', 'ErgoMesh', 8999.00, 12, '/images/products/ergomesh-chair.jpg'),
    ('b0000000-0000-4000-8000-000000000012', 'SPRT-YOG-001', 'Yoga Mat Pro 6mm',
        'Non-slip 6mm TPE yoga mat with alignment lines and carry strap. Eco-friendly and easy to clean.',
        'sports-fitness', 'Asana', 1199.00, 0, '/images/products/yoga-mat-pro.jpg');

-- -----------------------------------------------------------------------------
-- Orders, items, payments, shipments
-- Scenarios:
--   000101 DELIVERED  -> damaged item incident, awaiting human approval (REPLACEMENT)
--   000102 SHIPPED    -> shipment DELAYED, late-delivery incident still OPEN (untriaged)
--   000103 CANCELLED  -> cancellation APPROVED by SUPPORT_AGENT, payment refunded
--   000104 DELIVERED  -> wrong-item refund REJECTED by ADMIN
--   000105 PENDING    -> cash-on-delivery order, no incident
-- -----------------------------------------------------------------------------
INSERT INTO orders (id, order_number, user_id, status, total_amount, shipping_address, placed_at) VALUES
    ('c0000000-0000-4000-8000-000000000101', 'SC-2026-000101', 'a0000000-0000-4000-8000-000000000001',
        'DELIVERED', 9898.00,  '12 MG Road, Bengaluru, KA 560001, India',      now() - interval '12 days'),
    ('c0000000-0000-4000-8000-000000000102', 'SC-2026-000102', 'a0000000-0000-4000-8000-000000000001',
        'SHIPPED',   4897.00,  '12 MG Road, Bengaluru, KA 560001, India',      now() - interval '9 days'),
    ('c0000000-0000-4000-8000-000000000103', 'SC-2026-000103', 'a0000000-0000-4000-8000-000000000002',
        'CANCELLED', 64999.00, '7 Park Street, Kolkata, WB 700016, India',     now() - interval '4 days'),
    ('c0000000-0000-4000-8000-000000000104', 'SC-2026-000104', 'a0000000-0000-4000-8000-000000000002',
        'DELIVERED', 4298.00,  '7 Park Street, Kolkata, WB 700016, India',     now() - interval '15 days'),
    ('c0000000-0000-4000-8000-000000000105', 'SC-2026-000105', 'a0000000-0000-4000-8000-000000000001',
        'PENDING',   2299.00,  '12 MG Road, Bengaluru, KA 560001, India',      now() - interval '1 day');

INSERT INTO order_items (order_id, product_id, product_name, unit_price, quantity) VALUES
    ('c0000000-0000-4000-8000-000000000101', 'b0000000-0000-4000-8000-000000000001', 'Aurora Wireless Noise-Cancelling Headphones', 7999.00, 1),
    ('c0000000-0000-4000-8000-000000000101', 'b0000000-0000-4000-8000-000000000004', 'Volt 20000mAh Power Bank',                    1899.00, 1),
    ('c0000000-0000-4000-8000-000000000102', 'b0000000-0000-4000-8000-000000000005', 'TrailRunner Men''s Running Shoes',            3499.00, 1),
    ('c0000000-0000-4000-8000-000000000102', 'b0000000-0000-4000-8000-000000000007', 'Organic Cotton Crew T-Shirt',                  699.00, 2),
    ('c0000000-0000-4000-8000-000000000103', 'b0000000-0000-4000-8000-000000000003', 'Nimbus 14 Ultrabook (16GB RAM, 512GB SSD)',  64999.00, 1),
    ('c0000000-0000-4000-8000-000000000104', 'b0000000-0000-4000-8000-000000000009', 'Brewmaster Stainless Steel French Press (1L)', 1499.00, 1),
    ('c0000000-0000-4000-8000-000000000104', 'b0000000-0000-4000-8000-000000000010', 'Copper-Bottom Pressure Cooker 5L',            2799.00, 1),
    ('c0000000-0000-4000-8000-000000000105', 'b0000000-0000-4000-8000-000000000008', 'Monsoon Waterproof Rain Jacket',              2299.00, 1);

INSERT INTO payments (order_id, amount, refunded_amount, method, status, provider_reference, paid_at) VALUES
    ('c0000000-0000-4000-8000-000000000101', 9898.00,  0,        'CARD',       'CAPTURED', 'pay_demo_000101', now() - interval '12 days'),
    ('c0000000-0000-4000-8000-000000000102', 4897.00,  0,        'UPI',        'CAPTURED', 'pay_demo_000102', now() - interval '9 days'),
    ('c0000000-0000-4000-8000-000000000103', 64999.00, 64999.00, 'CARD',       'REFUNDED', 'pay_demo_000103', now() - interval '4 days'),
    ('c0000000-0000-4000-8000-000000000104', 4298.00,  0,        'NETBANKING', 'CAPTURED', 'pay_demo_000104', now() - interval '15 days'),
    ('c0000000-0000-4000-8000-000000000105', 2299.00,  0,        'COD',        'PENDING',  NULL,              NULL);

INSERT INTO shipments (order_id, carrier, tracking_number, status, shipped_at, estimated_delivery, delivered_at) VALUES
    ('c0000000-0000-4000-8000-000000000101', 'BlueDart',  'BD100000101', 'DELIVERED',
        now() - interval '11 days', current_date - 8, now() - interval '8 days'),
    ('c0000000-0000-4000-8000-000000000102', 'Delhivery', 'DL100000102', 'DELAYED',
        now() - interval '8 days',  current_date - 3, NULL),
    ('c0000000-0000-4000-8000-000000000104', 'DTDC',      'DT100000104', 'DELIVERED',
        now() - interval '14 days', current_date - 10, now() - interval '10 days'),
    ('c0000000-0000-4000-8000-000000000105', 'Delhivery', NULL,          'PENDING',
        NULL,                       current_date + 4, NULL);
-- Order 000103 was cancelled before dispatch, so it has no shipment.

-- -----------------------------------------------------------------------------
-- Incidents
-- -----------------------------------------------------------------------------
INSERT INTO incidents (id, order_id, reported_by, category, description, status, severity, proposed_action,
                       requires_human_approval, triage_summary, draft_resolution, triage_confidence,
                       triage_provider, triaged_at, resolved_at, correlation_id, created_at) VALUES
    ('d0000000-0000-4000-8000-000000000001', 'c0000000-0000-4000-8000-000000000101',
        'a0000000-0000-4000-8000-000000000001', 'DAMAGED_ITEM',
        'The headphones arrived with a cracked left ear cup and the right side has no sound. The outer box was dented.',
        'PENDING_APPROVAL', 'HIGH', 'REPLACEMENT', TRUE,
        'Delivered item reported physically damaged and non-functional within the 7-day damage window. Policy DAMAGED_DEFECTIVE_POLICY applies.',
        'Hi Priya, we are sorry your Aurora headphones arrived damaged. We have arranged a free replacement and a reverse pickup of the damaged unit. You will receive tracking details within 24 hours.',
        0.910, 'mock', now() - interval '6 days', NULL, 'seed-req-0001', now() - interval '7 days'),
    ('d0000000-0000-4000-8000-000000000002', 'c0000000-0000-4000-8000-000000000102',
        'a0000000-0000-4000-8000-000000000001', 'LATE_DELIVERY',
        'My order was supposed to arrive three days ago and tracking has not updated since it left the Mumbai hub.',
        'OPEN', NULL, NULL, FALSE, NULL, NULL, NULL, NULL, NULL, NULL, 'seed-req-0002', now() - interval '1 day'),
    ('d0000000-0000-4000-8000-000000000003', 'c0000000-0000-4000-8000-000000000103',
        'a0000000-0000-4000-8000-000000000002', 'OTHER',
        'I ordered the laptop by mistake with the wrong configuration. Please cancel the order before it ships.',
        'RESOLVED', 'MEDIUM', 'CANCELLATION', TRUE,
        'Customer requested cancellation of an unshipped order. Eligible for full cancellation under CANCELLATION_POLICY.',
        'Hi Arjun, your order SC-2026-000103 has been cancelled and a full refund of INR 64,999 has been issued to your original payment method. It should reflect within 5-7 business days.',
        0.950, 'mock', now() - interval '4 days' + interval '2 hours',
        now() - interval '3 days', 'seed-req-0003', now() - interval '4 days' + interval '1 hour'),
    ('d0000000-0000-4000-8000-000000000004', 'c0000000-0000-4000-8000-000000000104',
        'a0000000-0000-4000-8000-000000000002', 'WRONG_ITEM',
        'I received a different pressure cooker than the one shown on the product page. I want a refund.',
        'REJECTED', 'LOW', 'REFUND', TRUE,
        'Customer reports wrong item. Item reference on the package matches the ordered SKU; requires human verification.',
        'Hi Arjun, we checked the photos you shared and the item matches the ordered model (HOME-KIT-002). If something is still wrong, reply with a photo of the product label and we will take another look.',
        0.620, 'mock', now() - interval '9 days', now() - interval '8 days', 'seed-req-0004', now() - interval '9 days');

-- -----------------------------------------------------------------------------
-- Approval audit (human decisions; actor attribution)
-- -----------------------------------------------------------------------------
INSERT INTO approval_audit (incident_id, order_id, action, decision, actor_user_id, actor_role, reason, correlation_id, decided_at) VALUES
    ('d0000000-0000-4000-8000-000000000003', 'c0000000-0000-4000-8000-000000000103',
        'CANCELLATION', 'APPROVED', 'a0000000-0000-4000-8000-000000000003', 'SUPPORT_AGENT',
        'Order not yet dispatched; full cancellation and refund per policy.', 'seed-req-0005',
        now() - interval '3 days'),
    ('d0000000-0000-4000-8000-000000000004', 'c0000000-0000-4000-8000-000000000104',
        'REFUND', 'REJECTED', 'a0000000-0000-4000-8000-000000000004', 'ADMIN',
        'Customer photos show the correct SKU label; item matches order. Offered further review.', 'seed-req-0006',
        now() - interval '8 days');

-- -----------------------------------------------------------------------------
-- Policy chunks (RAG corpus for incident triage). Embeddings backfilled by ai-service.
-- -----------------------------------------------------------------------------
INSERT INTO policy_chunks (policy_code, title, chunk_index, content, applies_to, metadata) VALUES
    ('RETURN_REFUND_POLICY', 'Returns and Refunds', 0,
        'Most items can be returned within 10 days of delivery if unused and in original packaging. Electronics must be returned with all accessories and the original box. Apparel and footwear must have tags attached.',
        ARRAY['WRONG_ITEM', 'DAMAGED_ITEM', 'OTHER'], '{"version": "2026-01", "owner": "support-ops"}'),
    ('RETURN_REFUND_POLICY', 'Returns and Refunds', 1,
        'Refunds are issued to the original payment method within 5-7 business days after the returned item passes inspection. Cash-on-delivery orders are refunded by bank transfer or store credit.',
        ARRAY['WRONG_ITEM', 'DAMAGED_ITEM', 'PAYMENT_ISSUE'], '{"version": "2026-01", "owner": "support-ops"}'),
    ('RETURN_REFUND_POLICY', 'Returns and Refunds', 2,
        'Every refund, regardless of amount, must be approved by a SUPPORT_AGENT or ADMIN before it is executed. Automated systems may only draft a refund recommendation.',
        ARRAY['WRONG_ITEM', 'DAMAGED_ITEM', 'MISSING_ITEM', 'PAYMENT_ISSUE', 'LATE_DELIVERY', 'OTHER'], '{"version": "2026-01", "owner": "support-ops"}'),
    ('DAMAGED_DEFECTIVE_POLICY', 'Damaged or Defective Items', 0,
        'Items that arrive physically damaged or are defective must be reported within 7 days of delivery. Customers should share photos of the item and outer packaging. Eligible remedies are a free replacement or a full refund.',
        ARRAY['DAMAGED_ITEM'], '{"version": "2026-01", "owner": "support-ops"}'),
    ('DAMAGED_DEFECTIVE_POLICY', 'Damaged or Defective Items', 1,
        'Replacement is preferred when the product is in stock; otherwise offer a full refund. A free reverse pickup is scheduled for the damaged unit. Damage to electronics above INR 5,000 is classified HIGH severity.',
        ARRAY['DAMAGED_ITEM'], '{"version": "2026-01", "owner": "support-ops"}'),
    ('LATE_DELIVERY_POLICY', 'Late or Delayed Deliveries', 0,
        'If a shipment is more than 2 days past its estimated delivery date, contact the carrier for a status update and inform the customer of the revised date. Delays of 7 or more days, or shipments marked LOST, are classified HIGH severity.',
        ARRAY['LATE_DELIVERY'], '{"version": "2026-01", "owner": "logistics"}'),
    ('LATE_DELIVERY_POLICY', 'Late or Delayed Deliveries', 1,
        'For lost shipments the customer may choose a replacement or a full refund. For delays under 7 days, the recommended resolution is an apology with updated tracking information; no refund is offered by default.',
        ARRAY['LATE_DELIVERY'], '{"version": "2026-01", "owner": "logistics"}'),
    ('CANCELLATION_POLICY', 'Order Cancellations', 0,
        'Orders can be cancelled free of charge any time before they are dispatched. Once a shipment is IN_TRANSIT, the order cannot be cancelled and the customer must use the return process after delivery.',
        ARRAY['OTHER', 'LATE_DELIVERY'], '{"version": "2026-01", "owner": "support-ops"}'),
    ('CANCELLATION_POLICY', 'Order Cancellations', 1,
        'All cancellations require human approval by a SUPPORT_AGENT or ADMIN. On approval, any captured payment is fully refunded to the original payment method.',
        ARRAY['OTHER', 'PAYMENT_ISSUE'], '{"version": "2026-01", "owner": "support-ops"}'),
    ('WRONG_MISSING_ITEM_POLICY', 'Wrong or Missing Items', 0,
        'If the customer received a different item than ordered, or an item is missing from the package, verify the SKU on the package label against the order. Confirmed cases are eligible for replacement of the correct item or a refund for the missing item.',
        ARRAY['WRONG_ITEM', 'MISSING_ITEM'], '{"version": "2026-01", "owner": "support-ops"}'),
    ('PAYMENT_ISSUE_POLICY', 'Payment Issues', 0,
        'For duplicate charges or payments debited without an order confirmation, verify the payment status with the gateway reference. Failed payments are auto-reversed by the bank within 5-7 business days; confirmed duplicate captures require a refund approved by a SUPPORT_AGENT or ADMIN.',
        ARRAY['PAYMENT_ISSUE'], '{"version": "2026-01", "owner": "payments"}'),
    ('ESCALATION_POLICY', 'Escalation and Human Review', 0,
        'Escalate to a human agent when the AI triage confidence is below 0.6, the order value exceeds INR 50,000, the customer reports a safety hazard, or the same customer has raised three or more incidents in 30 days.',
        ARRAY['DAMAGED_ITEM', 'MISSING_ITEM', 'WRONG_ITEM', 'LATE_DELIVERY', 'PAYMENT_ISSUE', 'OTHER'], '{"version": "2026-01", "owner": "support-ops"}');
