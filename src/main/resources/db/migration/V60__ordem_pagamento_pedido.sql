ALTER TABLE configuracao ADD COLUMN IF NOT EXISTS pagamento_antes_entrega boolean NOT NULL DEFAULT false;
ALTER TABLE configuracao ADD COLUMN ordem_pagamento_pedido varchar(24);
