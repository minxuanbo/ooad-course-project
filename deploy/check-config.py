#!/usr/bin/env python3
"""发布前校验非秘密配置、资源入口和文件引用；不连接Docker或服务器。"""
import argparse
from ipaddress import IPv4Address, IPv4Network
import os
from pathlib import Path
import re
from urllib.parse import urlsplit
import yaml


def valid_redis_host(host):
    """字面 IPv4 限于私网。DNS 的解析与可达性留给发布网络核查。"""
    if re.fullmatch(r'[0-9.]+', host):
        try:
            address = IPv4Address(host)
        except ValueError:
            return False
        return any(address in IPv4Network(block) for block in
                   ('10.0.0.0/8', '172.16.0.0/12', '192.168.0.0/16'))
    return (host != 'localhost' and len(host) <= 253 and
            all(re.fullmatch(r'[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?', label)
                for label in host.split('.')))


def validate_runtime(settings):
    """部署前区分两端支持的策略，校验内网连接参数和授权缓存配置。"""
    common = {'structured', 'ddd', 'fullpower'}
    for key in ('RBAC_BACKEND_STRATEGY', 'COURSE_BACKEND_STRATEGY'):
        if settings.get(key, 'ddd') not in common:
            raise ValueError('INVALID_' + key)
    endpoints = set()
    for prefix, default in [('REDIS_', 'rbac-redis'), ('COURSE_REDIS_', 'course-redis')]:
        host = settings.get(prefix + 'HOST', default).lower().removesuffix('.')
        if not valid_redis_host(host):
            raise ValueError('INVALID_' + prefix + 'HOST')
        port = settings.get(prefix + 'PORT', '6379')
        if not re.fullmatch(r'[0-9]{1,5}', port) or not 1 <= int(port) <= 65535:
            raise ValueError('INVALID_' + prefix + 'PORT')
        endpoints.add((host, int(port)))
    if len(endpoints) != 2:
        raise ValueError('SHARED_REDIS_ENDPOINT')
    if settings.get('APP_CACHE_ENABLED', 'false') not in ('true', 'false'):
        raise ValueError('INVALID_APP_CACHE_ENABLED')
    ttl = settings.get('APP_CACHE_TTL_SECONDS', '60')
    if not re.fullmatch(r'[1-9][0-9]{0,18}', ttl) or int(ttl) > (2**63 - 1) // 1000:
        raise ValueError('INVALID_APP_CACHE_TTL_SECONDS')
    if not re.fullmatch(r'[A-Za-z0-9_-]+', settings.get('APP_CACHE_NAMESPACE', 'rbac')):
        raise ValueError('INVALID_APP_CACHE_NAMESPACE')


def main():
    """拒绝占位镜像、多副本及错误公网地址，渲染文件只允许写忽略目录。"""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--env', required=True, type=Path)
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    settings = {}
    for line in args.env.read_text(encoding='utf-8').splitlines():
        if line.strip() and not line.lstrip().startswith('#'):
            key, value = line.split('=', 1)
            if not re.fullmatch(r'[A-Z][A-Z0-9_]*', key):
                raise ValueError('INVALID_CONFIGURATION_KEY')
            settings[key] = value
    validate_runtime(settings)
    for key in ('RELEASE_ID', 'SECRET_PREFIX'):
        if not re.fullmatch(r'[A-Za-z0-9_.-]+', settings[key]):
            raise ValueError('INVALID_RELEASE_OR_SECRET_PREFIX')
    if not re.fullmatch(r'[A-Za-z0-9_-]{1,16}', settings.get('RBAC_PROTECTION_VERSION', '')):
        raise ValueError('INVALID_RBAC_PROTECTION_VERSION')
    if settings.get('APP_REPLICAS', '0') not in ('0', '1'):
        raise ValueError('SINGLE_REPLICA_REQUIRED')
    # 仅允许华为云 SWR 仓库的明确版本或摘要，避免误拉公共仓库的同名镜像。
    reference = re.compile(
        r'swr\.[a-z0-9-]+\.myhuaweicloud\.com/[a-z0-9_./-]+'
        r'(?::[A-Za-z0-9_][A-Za-z0-9_.-]*|@sha256:[0-9a-f]{64})')
    for key, value in settings.items():
        if key.endswith('_IMAGE') and (not reference.fullmatch(value)
                                       or value.lower().endswith(':latest')):
            raise ValueError('FIXED_IMAGE_REFERENCE_REQUIRED:' + key)
    volumes = [settings.get(name + '_VOLUME', '') for name in
               ('MYSQL', 'PROMETHEUS', 'RBAC_REDIS', 'COURSE_REDIS', 'MONGO', 'MONGO_CONFIG')]
    if len(set(volumes)) != len(volumes) or not all(
            re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9_.-]*', value) for value in volumes):
        raise ValueError('UNIQUE_DATA_VOLUMES_REQUIRED')
    if not re.fullmatch(r'[a-z][a-z0-9-]{0,61}[a-z0-9]', settings.get('MONGO_MEMBER_HOST', '')):
        raise ValueError('INVALID_MONGO_MEMBER_HOST')
    for key in ('COURSE_PUBLIC_ORIGIN', 'RBAC_PUBLIC_ORIGIN'):
        value = settings[key]
        try:
            parsed = urlsplit(value)
            # urlsplit 只在读取 port 属性时检查数字格式和端口上限。
            port = parsed.port
        except ValueError:
            raise ValueError('PUBLIC_ORIGIN_REQUIRED:' + key) from None
        if (parsed.scheme not in ('http', 'https') or not parsed.hostname
                or parsed.username is not None or parsed.path or '?' in value or '#' in value
                or port == 0 or parsed.netloc.endswith(':') or any(c.isspace() for c in value)):
            raise ValueError('PUBLIC_ORIGIN_REQUIRED:' + key)
    text = (root / 'deploy/stack.yml').read_text(encoding='utf-8')
    def substitute(match):
        """仅替换Compose变量，不执行shell或文件中任何代码。"""
        key, operator, argument = match.groups()
        value = settings.get(key)
        if operator == ':-':
            return value or argument
        if operator == ':?' and not value:
            raise ValueError('REQUIRED_CONFIGURATION_MISSING:' + key)
        return value if value is not None else os.environ[key]
    rendered = re.sub(r'\$\{([A-Z][A-Z0-9_]*)(?:(:-|:\?)([^}]*))?\}', substitute, text)
    stack = yaml.safe_load(rendered)
    for name, service in stack['services'].items():
        image = service['image']
        if not reference.fullmatch(image) or image.lower().endswith(':latest'):
            raise ValueError('FIXED_IMAGE_REFERENCE_REQUIRED:' + name)
    for config in stack['configs'].values():
        if not (root / 'deploy' / config['file']).resolve().is_file():
            raise ValueError('CONFIG_FILE_MISSING')
    for name in ('rbac', 'course'):
        service = stack['services'][name + '-backend']
        strategy = settings.get(name.upper() + '_BACKEND_STRATEGY', 'ddd')
        if service['environment']['APP_BACKEND_STRATEGY'] != strategy:
            raise ValueError('STRATEGY_MISMATCH')
        secrets = {item['target']: item['source'] for item in service['secrets']}
        if secrets.get('spring.data.redis.password') != name + '_redis_password':
            raise ValueError('REDIS_SECRET_REQUIRED')
        if name == 'rbac' and secrets.get('spring.data.mongodb.uri') != 'rbac_audit_mongo_uri':
            raise ValueError('MONGO_SECRET_REQUIRED')
    if args.output:
        target = args.output.resolve()
        if not target.is_relative_to(root / '.local') or target.exists():
            raise ValueError('NEW_PRIVATE_OUTPUT_REQUIRED')
        target.write_text(rendered, encoding='utf-8')
    print(f"Configuration valid: {len(stack['services'])} Swarm service definitions, independent backend strategies, "
          "public TCP 80/8088. No deployment performed.")


if __name__ == '__main__':
    main()
