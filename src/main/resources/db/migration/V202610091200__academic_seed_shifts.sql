-- Módulo academic: valores iniciais da lista configurável de turnos (EST-03, RF012).
-- Documento de Requisitos, Seção 6, item 6: turnos como lista configurável. O administrador pode
-- cadastrar outros e inativar estes pela API (/shifts). Ids fixos para o seed ser reproduzível (D21).

INSERT INTO academic_shift (id, name, status) VALUES
    ('7c1e3a52-0b7e-4c51-9a77-2f1d6a0e0001', 'Matutino', 'ACTIVE'),
    ('7c1e3a52-0b7e-4c51-9a77-2f1d6a0e0002', 'Vespertino', 'ACTIVE'),
    ('7c1e3a52-0b7e-4c51-9a77-2f1d6a0e0003', 'Noturno', 'ACTIVE');
