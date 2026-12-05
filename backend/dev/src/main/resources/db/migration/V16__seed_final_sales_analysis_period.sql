-- Dados fictícios para a apresentação de 10/11/2025 a 15/03/2026.
-- A análise agrupa pela data de entrega registrada em historico_pedidos.
-- Os pedidos são identificados pelo prefixo PED-FINAL e não alteram o estoque.

CREATE TEMPORARY TABLE carga_grafico_final ON COMMIT DROP AS
SELECT
    (mes.indice * 10 + produto.indice) AS numero,
    mes.entrega,
    produto.codigo,
    ((mes.indice + produto.indice * 2) % 4 + 1) AS quantidade,
    p.pro_id,
    p.pro_nome,
    p.pro_preco
FROM (VALUES
    (1, '2025-11-18 15:00:00+00'::timestamptz),
    (2, '2025-12-12 15:00:00+00'::timestamptz),
    (3, '2026-01-20 15:00:00+00'::timestamptz),
    (4, '2026-02-17 15:00:00+00'::timestamptz),
    (5, '2026-03-10 15:00:00+00'::timestamptz)
) AS mes(indice, entrega)
CROSS JOIN (VALUES
    (1, 'ROP-000001'),
    (2, 'ROP-000003'),
    (3, 'ROP-000006'),
    (4, 'ROP-000007')
) AS produto(indice, codigo)
JOIN produtos p ON p.pro_codigo = produto.codigo;

DO $$
BEGIN
    IF (SELECT count(*) FROM carga_grafico_final) <> 20 THEN
        RAISE EXCEPTION 'Carga do gráfico exige os quatro produtos demonstrativos da V4.';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM clientes WHERE cli_id = 'a1000000-0000-0000-0000-000000000002')
       OR NOT EXISTS (SELECT 1 FROM enderecos WHERE end_id = 'a1000000-0000-0000-0000-000000000003'
                      AND end_cli_id = 'a1000000-0000-0000-0000-000000000002') THEN
        RAISE EXCEPTION 'Carga do gráfico exige o cliente e endereço demonstrativos da V12.';
    END IF;
END $$;

INSERT INTO pedidos (ped_id, ped_codigo, ped_cli_id, ped_end_id, ped_status,
                     ped_subtotal, ped_frete, ped_desconto_cupons, ped_total, ped_created_at)
SELECT md5('jostore-final-order-' || numero)::uuid, 'PED-FINAL-' || lpad(numero::text, 2, '0'),
       'a1000000-0000-0000-0000-000000000002'::uuid,
       'a1000000-0000-0000-0000-000000000003'::uuid, 'ENTREGUE',
       pro_preco * quantidade, 0, 0, pro_preco * quantidade, entrega - interval '3 days'
FROM carga_grafico_final;

INSERT INTO itens_pedido (ipe_id, ipe_ped_id, ipe_pro_id, ipe_codigo_produto,
                          ipe_nome_produto, ipe_tamanho, ipe_preco_unitario, ipe_quantidade, ipe_total)
SELECT md5('jostore-final-item-' || numero)::uuid, md5('jostore-final-order-' || numero)::uuid,
       pro_id, codigo, pro_nome, 'M', pro_preco, quantidade, pro_preco * quantidade
FROM carga_grafico_final;

INSERT INTO historico_pedidos (id, order_id, previous_status, status, actor, occurred_at, description)
SELECT md5('jostore-final-history-' || numero)::uuid, md5('jostore-final-order-' || numero)::uuid,
       'EM_TRANSPORTE', 'ENTREGUE', 'ADMINISTRADOR', entrega, 'Entrega fictícia para demonstração do gráfico.'
FROM carga_grafico_final;
