-- Catálogo inicial (requerimiento, sección 7)
INSERT INTO products (sku, name, description, category, price) VALUES
  ('KB-001',  'Teclado mecánico',          'Switches rojos, distribución en español', 'Periféricos',    1299),
  ('MS-001',  'Mouse inalámbrico',         'Sensor óptico de 16 000 DPI',             'Periféricos',     649),
  ('PAD-001', 'Mousepad XL',               '90 x 40 cm, base antideslizante',         'Periféricos',     299),
  ('MON-27',  'Monitor 27" QHD',           'Panel IPS, 165 Hz',                       'Monitores',      5499),
  ('MON-32',  'Monitor 32" 4K',            'Panel IPS, 60 Hz',                        'Monitores',      8999),
  ('HS-001',  'Audífonos con micro',       'Sonido envolvente, micrófono desmontable', 'Audio',          1799),
  ('SPK-001', 'Bocinas 2.1',               'Subwoofer de 40 W',                       'Audio',          1499),
  ('SSD-1TB', 'SSD NVMe 1 TB',             'PCIe 4.0, hasta 7 000 MB/s',              'Almacenamiento', 1899),
  ('HDD-4TB', 'Disco duro 4 TB',           '7200 RPM, 3.5"',                          'Almacenamiento', 2299),
  ('LTD-001', 'Teclado edición limitada',  'Edición de colección',                    'Periféricos',    3999);

-- Stock inicial. MON-32 (2) sirve para probar concurrencia; LTD-001 (0), el rechazo
INSERT INTO stock (sku, available) VALUES
  ('KB-001',   50),
  ('MS-001',   80),
  ('PAD-001', 100),
  ('MON-27',   10),
  ('MON-32',    2),
  ('HS-001',   25),
  ('SPK-001',  15),
  ('SSD-1TB',  40),
  ('HDD-4TB',  20),
  ('LTD-001',   0);
