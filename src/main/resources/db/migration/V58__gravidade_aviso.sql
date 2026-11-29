ALTER TABLE admin_aviso ADD COLUMN gravidade varchar(12) NOT NULL DEFAULT 'aviso' CHECK (gravidade IN ('aviso', 'urgente'));
