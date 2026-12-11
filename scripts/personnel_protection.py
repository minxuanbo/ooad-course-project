"""离线首次接入读取与签名沿用 Java 持久化的认证格式。"""
import base64
import binascii
from dataclasses import dataclass, field
import hashlib
import hmac
import os
from pathlib import Path
import re
import struct


@dataclass(frozen=True)
class PersonnelProtection:
    """只在进程内持有解码后的密钥，从不输出配置内容。"""
    version: str
    aes_key: bytes = field(repr=False)
    hmac_key: bytes = field(repr=False)

    def __post_init__(self):
        if (not re.fullmatch(r'[A-Za-z0-9_-]{1,16}', self.version)
                or len(self.aes_key) != 32 or len(self.hmac_key) != 32
                or hmac.compare_digest(self.aes_key, self.hmac_key)):
            raise ValueError('PERSONNEL_PROTECTION_CONFIG_INVALID')

    @classmethod
    def from_runtime(cls):
        """读取进程环境，容器中也接受现有 Swarm secret 挂载。"""
        def key(name):
            value = os.environ.get(name)
            if value is None:
                try:
                    value = (Path('/run/secrets') / name).read_text(encoding='ascii').rstrip('\r\n')
                except OSError:
                    raise ValueError('PERSONNEL_PROTECTION_CONFIG_INVALID') from None
            try:
                return base64.b64decode(value, validate=True)
            except (ValueError, binascii.Error):
                raise ValueError('PERSONNEL_PROTECTION_CONFIG_INVALID') from None

        return cls(os.environ.get('RBAC_PROTECTION_VERSION', ''),
                   key('RBAC_PROTECTION_AES_KEY'), key('RBAC_PROTECTION_HMAC_KEY'))

    def encrypt(self, purpose, value):
        """生成与 Java 列转换器相同的版本化密文，供虚构数据夹具使用。"""
        from cryptography.hazmat.primitives.ciphers.aead import AESGCM

        if value is None:
            return None
        nonce = os.urandom(12)
        associated = f'rbac:{purpose}:{self.version}'.encode('utf-8')
        content = AESGCM(self.aes_key).encrypt(nonce, value.encode('utf-8'), associated)
        return f'{self.version}.' + base64.b64encode(nonce + content).decode('ascii')

    def phone_index(self, phone):
        """保留手机号精确查找和唯一性，不给名称搜索增加可见索引。"""
        if phone is None:
            return None
        message = f'rbac:phone-index:{self.version}:{phone}'.encode('utf-8')
        return hmac.new(self.hmac_key, message, hashlib.sha256).hexdigest()

    def decrypt(self, purpose, stored):
        """先核对版本和 GCM 标签，再提供解密后的字段。"""
        from cryptography.exceptions import InvalidTag
        from cryptography.hazmat.primitives.ciphers.aead import AESGCM

        if stored is None:
            return None
        prefix = self.version + '.'
        if not stored.startswith(prefix):
            raise ValueError('PERSONNEL_DATA_INVALID')
        try:
            envelope = base64.b64decode(stored[len(prefix):], validate=True)
            if len(envelope) < 28:
                raise ValueError()
            associated = f'rbac:{purpose}:{self.version}'.encode('utf-8')
            return AESGCM(self.aes_key).decrypt(envelope[:12], envelope[12:], associated).decode('utf-8')
        except (InvalidTag, ValueError, binascii.Error):
            raise ValueError('PERSONNEL_DATA_INVALID') from None

    def sign(self, purpose, owner, fields):
        """Java 兼容的有序 UTF-8 长度前缀，空值编码为 -1。"""
        mac = hmac.new(self.hmac_key, digestmod=hashlib.sha256)
        for value in (self.version, purpose, owner, *fields):
            data = None if value is None else value.encode('utf-8')
            mac.update(struct.pack('>i', -1 if data is None else len(data)))
            if data is not None:
                mac.update(data)
        return f'{self.version}.{mac.hexdigest()}'

    def verify(self, signature, purpose, owner, fields):
        """以固定时间比较签名，避免在错误回显中暴露数据。"""
        expected = self.sign(purpose, owner, fields)
        if not signature or not signature.isascii() or not hmac.compare_digest(expected, signature):
            raise ValueError('PERSONNEL_DATA_INVALID')
