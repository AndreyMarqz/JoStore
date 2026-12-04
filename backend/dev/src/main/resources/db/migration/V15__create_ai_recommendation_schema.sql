CREATE TABLE preferencias_cliente (
    pref_id UUID PRIMARY KEY,
    pref_cli_id UUID NOT NULL REFERENCES clientes(cli_id) ON DELETE CASCADE,
    pref_cat_id UUID NOT NULL REFERENCES categorias_produto(cat_id),
    pref_created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_preferencias_cliente_categoria UNIQUE (pref_cli_id, pref_cat_id)
);

CREATE TABLE perfis_recomendacao (
    prf_cli_id UUID NOT NULL REFERENCES clientes(cli_id) ON DELETE CASCADE,
    prf_cat_id UUID NOT NULL REFERENCES categorias_produto(cat_id),
    prf_pontos NUMERIC(12, 2) NOT NULL DEFAULT 0,
    prf_updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (prf_cli_id, prf_cat_id)
);

CREATE TABLE conversas_ia (
    conv_id UUID PRIMARY KEY,
    conv_cli_id UUID NOT NULL REFERENCES clientes(cli_id) ON DELETE CASCADE,
    conv_created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE mensagens_ia (
    msg_id UUID PRIMARY KEY,
    msg_conv_id UUID NOT NULL REFERENCES conversas_ia(conv_id) ON DELETE CASCADE,
    msg_cli_id UUID NOT NULL REFERENCES clientes(cli_id) ON DELETE CASCADE,
    msg_papel VARCHAR(20) NOT NULL,
    msg_conteudo TEXT NOT NULL,
    msg_created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_mensagens_ia_papel CHECK (msg_papel IN ('CLIENTE', 'ASSISTENTE'))
);

CREATE TABLE mensagens_ia_produtos (
    mip_msg_id UUID NOT NULL REFERENCES mensagens_ia(msg_id) ON DELETE CASCADE,
    mip_pro_id UUID NOT NULL REFERENCES produtos(pro_id),
    PRIMARY KEY (mip_msg_id, mip_pro_id)
);

CREATE TABLE feedbacks_chat_ia (
    fdb_id UUID PRIMARY KEY,
    fdb_msg_id UUID NOT NULL UNIQUE REFERENCES mensagens_ia(msg_id) ON DELETE CASCADE,
    fdb_util BOOLEAN NOT NULL,
    fdb_created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_pedidos_cliente_entregue_recomendacao ON pedidos(ped_cli_id, ped_status);
CREATE INDEX ix_mensagens_ia_cliente ON mensagens_ia(msg_cli_id, msg_created_at DESC);
